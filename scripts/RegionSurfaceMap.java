import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.zip.InflaterInputStream;

/// Renders the saved surface of a McRegion world around a block position as a top-down PNG
/// (north up, east right), with chunk borders drawn and undecorated chunks tinted red.
/// Shallow water is drawn lighter, as in game.
///
/// Usage: `java scripts/RegionSurfaceMap.java <world dir> <block x> <block z> <radius> <out.png> [scale] [notint]`
public class RegionSurfaceMap {

    public static void main(String[] args) throws IOException {
        Path world = Path.of(args[0]);
        int cx = Integer.parseInt(args[1]);
        int cz = Integer.parseInt(args[2]);
        int radius = Integer.parseInt(args[3]);
        Path out = Path.of(args[4]);
        int scale = args.length > 5 ? Integer.parseInt(args[5]) : 6;
        boolean tint = args.length <= 6 || !args[6].equals("notint");
        boolean heights = System.getenv("HEIGHTS") != null;

        int x0 = cx - radius, z0 = cz - radius, size = radius * 2;
        var img = new BufferedImage(size * scale, size * scale, BufferedImage.TYPE_INT_RGB);
        var chunks = new HashMap<Long, Map<String, Object>>();

        for (int z = 0; z < size; z++) {
            for (int x = 0; x < size; x++) {
                int bx = x0 + x, bz = z0 + z;
                Map<String, Object> level = chunk(world, chunks, bx >> 4, bz >> 4);
                int rgb;
                if (level == null) {
                    rgb = 0x000000;
                }
                else {
                    byte[] blocks = (byte[]) level.get("Blocks");
                    int base = ((bx & 15) << 11) | ((bz & 15) << 7);
                    int y = 127;
                    while (y > 0 && isClear(blocks[base + y] & 0xff)) {
                        y--;
                    }
                    int id = blocks[base + y] & 0xff;
                    rgb = color(id);
                    if (id == 8 || id == 9) {
                        int d = 0;
                        while (y - d > 0 && isWater(blocks[base + y - d] & 0xff)) {
                            d++;
                        }
                        rgb = mix(color(blocks[base + y - d] & 0xff), rgb, Math.min(1.0, 0.35 + d * 0.12));
                    }
                    else {
                        rgb = shade(rgb, 0.75 + (y - 64) * 0.015);
                    }
                    if (heights) {
                        // Floor height under water and plants: grey by height, y=62 exactly in red.
                        int f = 127;
                        while (f > 0 && (isClear(blocks[base + f] & 0xff) || isWater(blocks[base + f] & 0xff))) {
                            f--;
                        }
                        int g = Math.max(0, Math.min(255, 128 + (f - 62) * 12));
                        rgb = f == 62 ? 0xc03030 : (g << 16) | (g << 8) | g;
                    }
                    if (tint && (byte) level.get("TerrainPopulated") == 0) {
                        rgb = mix(rgb, 0xff0000, 0.4);
                    }
                }
                for (int py = 0; py < scale; py++) {
                    for (int px = 0; px < scale; px++) {
                        boolean border = (px == 0 && (bx & 15) == 0) || (py == 0 && (bz & 15) == 0);
                        img.setRGB(x * scale + px, z * scale + py, border ? mix(rgb, 0xff00ff, 0.6) : rgb);
                    }
                }
            }
        }
        // Mark the centre block.
        for (int i = 0; i < scale; i++) {
            img.setRGB(radius * scale + i, radius * scale + scale / 2, 0xffff00);
            img.setRGB(radius * scale + scale / 2, radius * scale + i, 0xffff00);
        }
        ImageIO.write(img, "png", out.toFile());

        if (System.getenv("FLOOR") != null) {
            // Floor height (top block that is not clear or water) and its block, per column.
            // FLOOR=top keeps water.
            boolean top = System.getenv("FLOOR").equals("top");
            System.out.println("floor y:block (rows z, columns x from " + x0 + "):");
            for (int z = 0; z < size; z++) {
                var row = new StringBuilder(String.format("%6d ", z0 + z));
                for (int x = 0; x < size; x++) {
                    int bx = x0 + x, bz = z0 + z;
                    byte[] blocks = (byte[]) chunk(world, chunks, bx >> 4, bz >> 4).get("Blocks");
                    int base = ((bx & 15) << 11) | ((bz & 15) << 7);
                    int y = 127;
                    while (y > 0 && (isClear(blocks[base + y] & 0xff) || (!top && isWater(blocks[base + y] & 0xff)))) {
                        y--;
                    }
                    row.append((bx & 15) == 0 ? '|' : ' ').append(String.format("%2d%c", y,
                        switch (blocks[base + y] & 0xff) {
                            case 1 -> 's';
                            case 2 -> 'g';
                            case 3 -> 'd';
                            case 12 -> 'S';
                            case 13 -> 'v';
                            case 24 -> 'T';
                            case 82 -> 'c';
                            case 8, 9 -> 'w';
                            case 17 -> 'W';
                            case 18 -> 'L';
                            case 78 -> 'n';
                            case 80 -> 'N';
                            default -> '?';
                        }));
                }
                System.out.println(row);
            }
        }

        // TerrainPopulated per chunk: P decorated, . not decorated, - missing.
        System.out.println("TerrainPopulated (rows z, columns x):");
        for (int z = z0 >> 4; z <= (z0 + size - 1) >> 4; z++) {
            var row = new StringBuilder(String.format("%6d ", z));
            for (int x = x0 >> 4; x <= (x0 + size - 1) >> 4; x++) {
                Map<String, Object> level = chunk(world, chunks, x, z);
                if (System.getenv("LASTUPDATE") != null) {
                    // World time of the chunk's last save, minus LASTUPDATE, in seconds.
                    long base = Long.parseLong(System.getenv("LASTUPDATE"));
                    row.append(level == null ? "      -" : String.format("%7d", (((Number) level.get("LastUpdate")).longValue() - base) / 20));
                    continue;
                }
                row.append(level == null ? '-' : (byte) level.get("TerrainPopulated") != 0 ? 'P' : '.');
            }
            System.out.println(row);
        }
        System.out.printf("chunks %d..%d x %d..%d, wrote %s%n", x0 >> 4, (x0 + size - 1) >> 4, z0 >> 4,
            (z0 + size - 1) >> 4, out);
    }

    static boolean isWater(int id) {
        return id == 8 || id == 9;
    }

    /// Blocks the map looks through: air, plants and snow cover.
    static boolean isClear(int id) {
        return id == 0 || id == 6 || id == 31 || id == 32 || id == 37 || id == 38 || id == 39 || id == 40
            || (id == 78 && !SNOW) || id == 83;
    }

    /// With SNOW set, snow layers count as the surface and draw white.
    static final boolean SNOW = System.getenv("SNOW") != null;

    static int color(int id) {
        return switch (id) {
            case 1 -> 0x7d7d7d; // stone
            case 2 -> 0x5d9a3c; // grass
            case 3 -> 0x86603f; // dirt
            case 7 -> 0x222222; // bedrock
            case 8, 9 -> 0x2a46d8; // water
            case 10, 11 -> 0xd86a10; // lava
            case 12 -> 0xdbd3a0; // sand
            case 13 -> 0x857f7e; // gravel
            case 17 -> 0x6b5430; // log
            case 18 -> 0x2f6e1c; // leaves
            case 24 -> 0xcfc58c; // sandstone
            case 79 -> 0xa0c0ff; // ice
            case 78, 80 -> 0xf0f0f0; // snow layer, snow block
            case 82 -> 0x9fa4b1; // clay
            default -> 0xff00ff;
        };
    }

    static int shade(int rgb, double f) {
        f = Math.max(0.3, Math.min(1.3, f));
        int r = (int) Math.min(255, ((rgb >> 16) & 255) * f);
        int g = (int) Math.min(255, ((rgb >> 8) & 255) * f);
        int b = (int) Math.min(255, (rgb & 255) * f);
        return (r << 16) | (g << 8) | b;
    }

    static int mix(int a, int b, double t) {
        int r = (int) (((a >> 16) & 255) * (1 - t) + ((b >> 16) & 255) * t);
        int g = (int) (((a >> 8) & 255) * (1 - t) + ((b >> 8) & 255) * t);
        int bl = (int) ((a & 255) * (1 - t) + (b & 255) * t);
        return (r << 16) | (g << 8) | bl;
    }

    @SuppressWarnings("unchecked")
    static Map<String, Object> chunk(Path world, Map<Long, Map<String, Object>> cache, int x, int z)
        throws IOException {
        long key = ((long) x << 32) | (z & 0xffffffffL);
        if (cache.containsKey(key)) {
            return cache.get(key);
        }
        Map<String, Object> level = null;
        Path region = world.resolve("region").resolve("r." + (x >> 5) + "." + (z >> 5) + ".mcr");
        if (Files.exists(region)) {
            try (var raf = new RandomAccessFile(region.toFile(), "r")) {
                raf.seek(4L * ((x & 31) + (z & 31) * 32));
                int loc = raf.readInt();
                if (loc != 0) {
                    raf.seek((long) (loc >>> 8) * 4096);
                    int len = raf.readInt();
                    int type = raf.readByte();
                    if (type != 2) {
                        throw new IOException("chunk " + x + "," + z + ": compression " + type);
                    }
                    byte[] data = new byte[len - 1];
                    raf.readFully(data);
                    var in = new DataInputStream(new InflaterInputStream(new ByteArrayInputStream(data)));
                    in.readByte();
                    in.readUTF();
                    var root = (Map<String, Object>) readPayload(in, 10);
                    level = (Map<String, Object>) root.get("Level");
                }
            }
        }
        cache.put(key, level);
        return level;
    }

    static Object readPayload(DataInputStream in, int type) throws IOException {
        return switch (type) {
            case 1 -> in.readByte();
            case 2 -> in.readShort();
            case 3 -> in.readInt();
            case 4 -> in.readLong();
            case 5 -> in.readFloat();
            case 6 -> in.readDouble();
            case 7 -> {
                byte[] b = new byte[in.readInt()];
                in.readFully(b);
                yield b;
            }
            case 8 -> in.readUTF();
            case 9 -> {
                int elem = in.readByte();
                int n = in.readInt();
                var list = new ArrayList<>(n);
                for (int i = 0; i < n; i++) {
                    list.add(readPayload(in, elem));
                }
                yield list;
            }
            case 10 -> {
                var map = new HashMap<String, Object>();
                int t;
                while ((t = in.readByte()) != 0) {
                    String name = in.readUTF();
                    map.put(name, readPayload(in, t));
                }
                yield map;
            }
            case 11 -> {
                int[] a = new int[in.readInt()];
                for (int i = 0; i < a.length; i++) {
                    a[i] = in.readInt();
                }
                yield a;
            }
            case 12 -> {
                long[] a = new long[in.readInt()];
                for (int i = 0; i < a.length; i++) {
                    a[i] = in.readLong();
                }
                yield a;
            }
            default -> throw new IOException("NBT tag type " + type);
        };
    }
}
