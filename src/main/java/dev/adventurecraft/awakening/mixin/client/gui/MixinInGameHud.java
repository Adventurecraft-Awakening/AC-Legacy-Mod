package dev.adventurecraft.awakening.mixin.client.gui;

import dev.adventurecraft.awakening.ACMod;
import dev.adventurecraft.awakening.chat.AnsiFormatter;
import dev.adventurecraft.awakening.client.gl.GLDevice;
import dev.adventurecraft.awakening.client.gui.AC_ChatScreen;
import dev.adventurecraft.awakening.common.*;
import dev.adventurecraft.awakening.dom.ExceptionNode;
import dev.adventurecraft.awakening.dom.MutableNode;
import dev.adventurecraft.awakening.dom.Node;
import dev.adventurecraft.awakening.dom.Style;
import dev.adventurecraft.awakening.extension.client.ExMinecraft;
import dev.adventurecraft.awakening.extension.client.gui.ExInGameHud;
import dev.adventurecraft.awakening.extension.client.options.ExGameOptions;
import dev.adventurecraft.awakening.extension.client.render.ExTextRenderer;
import dev.adventurecraft.awakening.extension.entity.ExEntity;
import dev.adventurecraft.awakening.extension.entity.ExMob;
import dev.adventurecraft.awakening.extension.inventory.ExPlayerInventory;
import dev.adventurecraft.awakening.extension.world.ExWorld;
import dev.adventurecraft.awakening.extension.world.ExWorldProperties;
import dev.adventurecraft.awakening.extension.world.chunk.ExChunkCache;
import dev.adventurecraft.awakening.extension.world.entity.EntityClass;
import dev.adventurecraft.awakening.image.Rgba;
import dev.adventurecraft.awakening.layout.Border;
import dev.adventurecraft.awakening.layout.IntRect;
import dev.adventurecraft.awakening.layout.Rect;
import dev.adventurecraft.awakening.util.DrawUtil;
import dev.adventurecraft.awakening.util.FacingUtil;
import dev.adventurecraft.awakening.script.ScriptUIContainer;
import dev.adventurecraft.awakening.text.RunStyle;
import dev.adventurecraft.awakening.text.TextLayout;
import dev.adventurecraft.awakening.text.TextLine;
import dev.adventurecraft.awakening.util.MathF;
import dev.adventurecraft.awakening.world.level.chunk.ChunkCacheStats;
import net.minecraft.client.Lighting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.ScreenSizeCalculator;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.GuiComponent;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.Tesselator;
import net.minecraft.world.ItemInstance;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.level.material.Material;
import net.minecraft.world.level.tile.Tile;
import net.minecraft.world.phys.HitType;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL12;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Overwrite;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.lang.management.BufferPoolMXBean;
import java.lang.management.ManagementFactory;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;

@Mixin(Gui.class)
public abstract class MixinInGameHud extends GuiComponent implements ExInGameHud {

    @Unique private static final long MAX_MESSAGE_AGE = 200 * 50;

    @Shadow private Random random;
    @Shadow private Minecraft minecraft;
    @Shadow private int tickCount;
    @Shadow private String nowPlayingString;
    @Shadow private int nowPlayingTime;
    @Shadow private boolean animateOverlayMessageColor;

    @Shadow
    protected abstract void renderPumpkin(int i, int j);

    @Shadow
    protected abstract void renderPortalOverlay(float f, int i, int j);

    @Shadow
    protected abstract void renderSlot(int i, int j, int k, float f);

    @Shadow
    protected abstract void renderVignette(float f, int i, int j);

    @Unique private ArrayDeque<AC_ChatMessage> chatMessages;
    /** Chunk cache stats for the debug screen, refreshed a few times a second: they walk every slot. */
    @Unique private ChunkCacheStats chunkStats;
    @Unique private long chunkStatsTime;
    @Unique public ScriptUIContainer scriptUI;
    @Unique public boolean hudEnabled = true;
    @Unique private int chatWidth;
    /** The JVM's pool of direct buffers (ByteBuffer.allocateDirect), looked up on first use. */
    @Unique private BufferPoolMXBean directBufferPool;

    @Inject(
        method = "<init>",
        at = @At("TAIL")
    )
    private void init(Minecraft var1, CallbackInfo ci) {
        this.chatMessages = new ArrayDeque<>();
        this.scriptUI = new ScriptUIContainer(0.0F, 0.0F, null);
    }

    /**
     * @author TechPizza
     * @reason full HUD revamp
     */
    @Overwrite
    public void render(float partialTick, boolean hasScreen, int mouseX, int mouseY) {
        final Minecraft mc = this.minecraft;
        final LocalPlayer player = mc.player;
        final Font font = mc.font;

        var scaler = new ScreenSizeCalculator(mc.options, mc.width, mc.height);
        final int screenWidth = scaler.getWidth();
        final int screenHeight = scaler.getHeight();

        var barRect = new IntRect(screenWidth / 2 - 91, screenHeight - 22, 182, 22);

        mc.gameRenderer.setScreenProjectionMatrix();
        GL11.glEnable(GL11.GL_BLEND);
        if (Minecraft.useFancyGraphics()) {
            this.renderVignette(player.getBrightness(partialTick), screenWidth, screenHeight);
        }

        if (!mc.options.thirdPersonView && !((ExMinecraft) mc).isCameraActive()) {
            ItemInstance headItem = player.inventory.getArmor(3);
            if (headItem != null && headItem.id == Tile.PUMPKIN.id) {
                this.renderPumpkin(screenWidth, screenHeight);
            }
        }

        if (mc.level != null) {
            String overlay = ((ExWorldProperties) mc.level.levelData).getOverlay();
            if (!overlay.isEmpty()) {
                this.renderOverlay(screenWidth, screenHeight, overlay);
            }
        }

        float portalTime = MathF.fastLerp(partialTick, player.oPortalTime, player.portalTime);
        if (portalTime > 0.0F) {
            this.renderPortalOverlay(portalTime, screenWidth, screenHeight);
        }

        if (mc.level != null) {
            // Refresh hudEnabled property (has to be here, because ui.hudEnabled can be set directly....)
            ((ExWorldProperties) mc.level.levelData).setHudEnabled(this.hudEnabled);
        }

        final int slotWidth = 20;

        if (this.hudEnabled) {
            final int maxHealth = ((ExMob) player).getMaxHealth();
            final int heartRows = (maxHealth - 1) / 40;

            GL11.glColor4f(1.0F, 1.0F, 1.0F, 1.0F);
            GL11.glBindTexture(GL11.GL_TEXTURE_2D, mc.textures.loadTexture("/gui/gui.png"));
            Inventory inv = player.inventory;
            this.blitOffset = -90.0F;
            // Render bar
            this.blit(barRect.left(), barRect.top(), 0, 0, barRect.width(), barRect.height());

            // Render off-hand slot outline.
            int offhandLeft = barRect.left() - 1 + ((ExPlayerInventory) inv).getOffhandSlot() * slotWidth;
            this.blit(offhandLeft, barRect.top() - 1, 24, 22, 48, barRect.height());

            // Render main-hand slot outline.
            int mainhandLeft = barRect.left() - 1 + inv.selected * slotWidth;
            this.blit(mainhandLeft, barRect.top() - 1, 0, 22, 24, barRect.height());

            GL11.glBindTexture(GL11.GL_TEXTURE_2D, mc.textures.loadTexture("/gui/icons.png"));

            // Render cross-hair
            GL11.glEnable(GL11.GL_BLEND);
            GL11.glBlendFunc(GL11.GL_ONE_MINUS_DST_COLOR, GL11.GL_ONE_MINUS_SRC_COLOR);
            this.blit(screenWidth / 2 - 7, screenHeight / 2 - 7, 0, 0, 16, 16);
            GL11.glDisable(GL11.GL_BLEND);

            final int lowHealthThreshold = 8;
            final int playerHealth = player.health;
            final int playerPrevHealth = player.lastHealth;
            this.random.setSeed(this.tickCount * 312871L);

            final int heartBot = barRect.top() - 10;
            final int heartTop = heartBot - 9 * heartRows;

            if (mc.gameMode.canHurtPlayer()) {
                int playerArmor = player.getArmor();
                boolean isInvulnerable = player.invulnerableTime >= 10 && player.invulnerableTime / 3 % 2 == 1;

                for (int armorIndex = 0; armorIndex < 10; ++armorIndex) {
                    int y = heartBot;
                    if (playerArmor > 0) {
                        int armorLeft = barRect.right() - armorIndex * 8 - 9;
                        int u = 25 - Integer.compare((armorIndex * 2 + 1), playerArmor) * 9;
                        this.blit(armorLeft, y, u, 9, 9, 9);
                    }

                    int heartLeft = barRect.left() + armorIndex * 8;
                    if (playerHealth <= lowHealthThreshold) {
                        y += this.random.nextInt(2);
                    }

                    for (int healthIndex = 0; healthIndex <= heartRows; ++healthIndex) {
                        if ((armorIndex + 1 + healthIndex * 10) * 4 <= maxHealth) {
                            int u0 = isInvulnerable ? 9 : 0;

                            this.blit(heartLeft, y, 16 + u0, 0, 9, 9);

                            if (isInvulnerable) {
                                int u1 = -1;
                                if (armorIndex * 4 + 3 + healthIndex * 40 < playerPrevHealth) {
                                    u1 = 70;
                                }
                                else if (armorIndex * 4 + 3 + healthIndex * 40 == playerPrevHealth) {
                                    u1 = 105;
                                }
                                else if (armorIndex * 4 + 2 + healthIndex * 40 == playerPrevHealth) {
                                    u1 = 79;
                                }
                                else if (armorIndex * 4 + 1 + healthIndex * 40 == playerPrevHealth) {
                                    u1 = 114;
                                }
                                if (u1 != -1) {
                                    this.blit(heartLeft, y, u1, 0, 9, 9);
                                }
                            }

                            int u2 = -1;
                            if (armorIndex * 4 + 3 + healthIndex * 40 < playerHealth) {
                                u2 = 52;
                            }
                            else if (armorIndex * 4 + 3 + healthIndex * 40 == playerHealth) {
                                u2 = 87;
                            }
                            else if (armorIndex * 4 + 2 + healthIndex * 40 == playerHealth) {
                                u2 = 61;
                            }
                            else if (armorIndex * 4 + 1 + healthIndex * 40 == playerHealth) {
                                u2 = 96;
                            }
                            if (u2 != -1) {
                                this.blit(heartLeft, y, u2, 0, 9, 9);
                            }
                        }
                        y -= 9;
                    }
                }
            }

            if (player.isUnderLiquid(Material.WATER)) {
                int airAlpha = (int) Math.ceil((player.airSupply - 2) * 10.0D / 300.0D);
                int airUsed = (int) Math.ceil(player.airSupply * 10.0D / 300.0D) - airAlpha;

                for (int bubbleIndex = 0; bubbleIndex < airAlpha + airUsed; ++bubbleIndex) {
                    int u = bubbleIndex < airAlpha ? 16 : 25;
                    int x = barRect.left() + bubbleIndex * 8;
                    int y = heartTop - 9;
                    this.blit(x, y, u, 18, 9, 9);
                }
            }
        }
        else {
            GL11.glDisable(GL11.GL_BLEND);
        }

        if (this.hudEnabled) {
            GL11.glEnable(GL12.GL_RESCALE_NORMAL);
            GL11.glPushMatrix();
            GL11.glRotatef(120.0F, 1.0F, 0.0F, 0.0F);
            Lighting.turnOn();
            GL11.glPopMatrix();

            for (int slot = 0; slot < 9; ++slot) {
                int x = barRect.left() + slot * slotWidth + 3;
                int y = barRect.top() + 3;
                this.renderSlot(slot, x, y, partialTick);
            }

            Lighting.turnOff();
            GL11.glDisable(GL12.GL_RESCALE_NORMAL);
        }

        int sleepTimer = player.getSleepTimer();
        if (sleepTimer > 0) {
            GL11.glDisable(GL11.GL_DEPTH_TEST);
            GL11.glDisable(GL11.GL_ALPHA_TEST);
            float sleepFactor = (float) sleepTimer / 100.0F;
            if (sleepFactor > 1.0F) {
                sleepFactor = 1.0F - (float) (sleepTimer - 100) / 10.0F;
            }

            int color = Rgba.withAlpha(0x101020, (int) (220.0F * sleepFactor));
            this.fill(0, 0, screenWidth, screenHeight, color);
            GL11.glEnable(GL11.GL_ALPHA_TEST);
            GL11.glEnable(GL11.GL_DEPTH_TEST);
        }

        GL11.glColor4f(1f, 1f, 1f, 1f);

        int x = 2;
        final int color0 = 0xffffff;
        final int color1 = 0xe0e0e0;

        if (mc.options.renderDebug) {
            int y = 2;
            if (Minecraft.sessionTime > 0L) {
                y += 32;
            }

            var ts = Tesselator.instance;
            var textState = ((ExTextRenderer) font).createState();
            textState.setShadowOffset(1, 1);

            textState.setColor(Rgba.withAlpha(color0, 0xff));
            textState.setShadowToColor();
            textState.begin(ts);

            textState.drawText(AC_Version.shortVersion, x, y);
            textState.drawText(mc.fpsString, x, y += 10);
            textState.drawText(mc.getChunkStatistics(), x, y += 10);
            if (mc.level != null && mc.level.chunkSource instanceof ExChunkCache chunkCache) {
                // W: world chunks loaded / slots, X: loaded chunks beyond the load distance, then
                // the memory of loaded chunks and of chunks waiting in queued tickets.
                long now = System.nanoTime();
                if (this.chunkStats == null || now - this.chunkStatsTime >= 250_000_000L) {
                    this.chunkStats = chunkCache.ac$getStats();
                    this.chunkStatsTime = now;
                }
                ChunkCacheStats stats = this.chunkStats;
                String chunksMsg = "W: %d/%d, X: %d, %dMB".formatted(
                    stats.loaded(),
                    stats.capacity(),
                    stats.far(),
                    (stats.loadedBytes() + stats.readyBytes()) / 1024L / 1024L
                );
                textState.drawText(chunksMsg, x, y += 10);
            }
            if (mc.level instanceof ExWorld world) {
                // L: queued light updates, LD: times the queue overflowed and was dropped.
                String lightMsg = "L: %d, LD: %d".formatted(world.ac$getLightUpdateCount(), world.ac$getLightUpdateDrops());
                textState.drawText(lightMsg, x, y += 10);
            }
            textState.drawText(mc.getEntityStatistics(), x, y += 10);
            textState.drawText(mc.getParticleStatistics(), x, y += 10);
            y += 10;

            textState.setColor(Rgba.withAlpha(color1, 0xff));
            textState.setShadowToColor();
            textState.resetFormat();

            long maxMem = Runtime.getRuntime().maxMemory();
            long totMem = Runtime.getRuntime().totalMemory();
            long freeMem = Runtime.getRuntime().freeMemory();
            long usedMem = totMem - freeMem;

            int y1 = 2;
            String usedMsg = "Used: %d%% (%dMB) of %dMB".formatted(
                usedMem * 100L / maxMem,
                usedMem / 1024L / 1024L,
                maxMem / 1024L / 1024L
            );
            textState.drawText(usedMsg, screenWidth - font.width(usedMsg) - 2, y1);

            String allocMsg = "Allocated: %d%% (%dMB)".formatted(totMem * 100L / maxMem, totMem / 1024L / 1024L);
            textState.drawText(allocMsg, screenWidth - font.width(allocMsg) - 2, y1 += 10);

            if (this.directBufferPool == null) {
                this.directBufferPool = ManagementFactory
                    .getPlatformMXBeans(BufferPoolMXBean.class)
                    .stream()
                    .filter(pool -> pool.getName().equals("direct"))
                    .findFirst()
                    .orElseThrow();
            }
            long directMem = this.directBufferPool.getMemoryUsed();
            String directMsg = "Direct: %dMB".formatted(directMem / 1024L / 1024L);
            textState.drawText(directMsg, screenWidth - font.width(directMsg) - 2, y1 += 10);
            y1 += 10;

            GLDevice.DeviceInfo glDeviceInfo = ((ExMinecraft) mc).getGlDevice().getDeviceInfo();
            long gpuBufMem = glDeviceInfo.bufferAllocatedBytes();
            long gpuBufCount = glDeviceInfo.bufferCount();
            String gpuBufMsg = "%d GL Buffers, %dMB".formatted(gpuBufCount, gpuBufMem / 1024L / 1024L);
            textState.drawText(gpuBufMsg, screenWidth - font.width(gpuBufMsg) - 2, y1 += 10);

            textState.drawText("XYZ: %.3f / %.5f / %.3f".formatted(player.x, player.y, player.z), x, y += 8);
            int facing = FacingUtil.getFacing(player.yRot);
            String facingName = FacingUtil.getFacingName(facing).toLowerCase();
            String facingText = "Facing: %s (%s) (%.1f / %.1f)".formatted(
                facingName,
                FacingUtil.getFacingDir(facing),
                player.yRot,
                player.xRot
            );
            textState.drawText(facingText, x, y += 8);
            y += 10;

            boolean useWorldGenImages = ((ExWorldProperties) mc.level.levelData).getWorldGenProps().useImages;
            if (useWorldGenImages) {
                int pX = (int) player.x;
                int pY = (int) player.z;
                int tH = AC_TerrainImage.getTerrainHeight(pX, pY);
                int wH = AC_TerrainImage.getWaterHeight(pX, pY);
                float tTemp = AC_TerrainImage.getTerrainTemperature(pX, pY);
                float tHumid = AC_TerrainImage.getTerrainHumidity(pX, pY);
                String msg = String.format("T: %d W: %d Temp: %.2f Humid: %.2f", tH, wH, tTemp, tHumid);
                textState.drawText(msg, x, y += 10);
            }

            var exPlayer = (ExEntity) player;
            var collideMsg = String.format("Collide XZ: %d / %d", exPlayer.getCollisionX(), exPlayer.getCollisionZ());
            textState.drawText(collideMsg, x, y += 10);
            y += 10;

            var hit = mc.hitResult;
            if (hit != null) {
                String targetMsg = "";
                String hitMsg = "";
                if (hit.hitType == HitType.TILE) {
                    int id = mc.level.getTile(hit.x, hit.y, hit.z);
                    int meta = mc.level.getData(hit.x, hit.y, hit.z);
                    // TODO: better tile names (BlockState)
                    Tile tile = Tile.tiles[id];
                    String name = tile != null ? tile.getName() : "<noname>";

                    targetMsg = String.format("Target Block: %d %d %d", hit.x, hit.y, hit.z);
                    hitMsg = String.format("%d:%d (%s)", id, meta, name);
                }
                else if (hit.hitType == HitType.ENTITY) {
                    Entity e = hit.entity;
                    targetMsg = String.format("Target Entity: %.1f %.1f %.1f", e.x, e.y, e.z);
                    hitMsg = ((EntityClass) e).getClassType() + "#" + Integer.toHexString(e.id);
                }
                textState.drawText(targetMsg, x, y += 10);
                textState.drawText(hitMsg, x, y += 10);
            }

            textState.end();
        }
        else {
            int y = 2; // 12 prev
            if (AC_DebugMode.active) {
                font.drawShadow(AC_Version.shortVersion, x, y, color0);
                y += 10;

                var gitMeta = ACMod.GIT_META;
                if (gitMeta != null && !gitMeta.isCleanTag) {
                    String branchHash = "Branch \"" + gitMeta.branch + "\" - " + gitMeta.version;
                    font.drawShadow(branchHash, x, y, color0);
                    y += 10;
                }

                font.drawShadow("Debug Active", x, y, color0);
                y += 10;
            }

            if (AC_DebugMode.levelEditing) {
                font.drawShadow("Map Editing", x, y, color0);
            }
        }

        GL11.glEnable(GL11.GL_BLEND);
        GL11.glBlendFunc(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA);

        if (this.nowPlayingTime > 0) {
            float partialTime = (float) this.nowPlayingTime - partialTick;
            int alpha = Math.min((int) (partialTime * 256.0F / 20.0F), 255);
            if (alpha > 0) {
                int color = color0;
                if (this.animateOverlayMessageColor) {
                    color = java.awt.Color.HSBtoRGB(partialTime / 50.0F, 0.7F, 0.6F) & color0;
                }

                int pX = screenWidth / 2 - font.width(this.nowPlayingString) / 2;
                font.draw(this.nowPlayingString, pX, screenHeight - 48 - 4, Rgba.withAlpha(color, alpha));
            }
        }

        GL11.glDisable(GL11.GL_ALPHA_TEST);
        GL11.glDisable(GL11.GL_DEPTH_TEST);

        this.scriptUI.render(font, mc.textures, partialTick);
        GL11.glEnable(GL11.GL_DEPTH_TEST);

        this.renderChat(screenWidth, screenHeight);
        GL11.glEnable(GL11.GL_ALPHA_TEST);
    }

    @Unique
    private void renderChat(int screenWidth, int screenHeight) {
        final var ts = Tesselator.instance;
        final Font font = this.minecraft.font;
        final ArrayDeque<AC_ChatMessage> messages = this.chatMessages;

        var shadowBorder = new Border(1, 1, 1, 0);
        final int messageSpacing = 2;
        final int lineHeight = 9;

        final int maxChatHeight;
        final boolean isChatOpen;
        if (this.minecraft.screen instanceof AC_ChatScreen) {
            maxChatHeight = screenHeight - 48 * 3;
            isChatOpen = true;
        }
        else {
            maxChatHeight = 100;
            isChatOpen = false;
        }

        this.chatWidth = Math.round(((ExGameOptions) this.minecraft.options).getChatWidth() * screenWidth);

        int chatHeight = 0;
        int chatY = screenHeight - 48;
        int x = 2;

        GL11.glEnable(GL11.GL_BLEND);

        GL11.glDisable(GL11.GL_TEXTURE_2D);
        ts.begin();
        for (AC_ChatMessage message : messages) {
            long age = message.getAgeInMillis();
            if (age >= MAX_MESSAGE_AGE && !isChatOpen) {
                continue;
            }
            int alpha = this.getMessageAlpha(age, isChatOpen);
            if (alpha <= 0) {
                continue;
            }

            int freeHeight = maxChatHeight - chatHeight;
            int freeLines = freeHeight / lineHeight;
            if (freeLines <= 0) {
                break;
            }

            if (message.needsRebuild(this.chatWidth)) {
                message.rebuild(font, this.chatWidth);
            }

            int usedLines = Math.min(freeLines, message.lines().size());
            int msgHeight = usedLines * lineHeight;
            int y = chatY - chatHeight - msgHeight;

            var rect = new Rect(x, y, chatWidth, msgHeight).expand(shadowBorder);
            DrawUtil.fillRect(ts, rect, Rgba.withAlpha(0, alpha / 2));

            chatHeight += msgHeight + messageSpacing;
        }
        ts.end();
        GL11.glEnable(GL11.GL_TEXTURE_2D);

        int stateHeight = 0;

        TextRendererState textState = ((ExTextRenderer) font).createState();
        textState.setShadowOffset(1, 1);
        var style = new RunStyle(AC_ChatMessage.RUN_SCHEMA);

        textState.begin(ts);
        for (AC_ChatMessage message : messages) {
            long age = message.getAgeInMillis();
            if (age >= MAX_MESSAGE_AGE && !isChatOpen) {
                continue;
            }
            int alpha = this.getMessageAlpha(age, isChatOpen);
            if (alpha <= 0) {
                continue;
            }

            int freeHeight = maxChatHeight - stateHeight;
            int freeLines = freeHeight / lineHeight;
            if (freeLines <= 0) {
                break;
            }

            TextLayout layout = message.layout();
            String text = layout.text();
            List<TextLine> lines = message.lines();
            int totalLines = lines.size();
            int usedLines = Math.min(freeLines, totalLines);
            int startLine = totalLines - usedLines;

            int msgHeight = usedLines * lineHeight;
            int y = chatY - stateHeight - msgHeight;

            for (int i = startLine; i < totalLines; i++) {
                TextLine line = lines.get(i);
                float lineX = x;
                for (int from = line.start(); from < line.end(); ) {
                    int span = layout.spanAt(from);
                    int to = Math.min(layout.spanEnd(span), line.end());
                    layout.spanStyle(span, style);

                    int color = style.isNull(Style.COLOR) ? 0xffffff : style.get(Style.COLOR);
                    textState.setColor(Rgba.withAlpha(color, alpha));
                    if (!style.isNull(Style.SHADOW_COLOR)) {
                        textState.setShadow(Rgba.withAlpha(style.get(Style.SHADOW_COLOR), alpha));
                    }
                    else {
                        textState.setShadowToColor();
                    }
                    textState.resetFormat();

                    lineX += textState.drawText(text, from, to, lineX, y).width();
                    from = to;
                }
                y += lineHeight;
            }

            stateHeight += msgHeight + messageSpacing;
        }
        textState.end();

        GL11.glDisable(GL11.GL_BLEND);
    }

    @Unique
    private int getMessageAlpha(long ageMillis, boolean isChatOpen) {
        if (isChatOpen) {
            return 255;
        }

        double age = 1.0D - (double) ageMillis / MAX_MESSAGE_AGE;
        age = MathF.saturate(10.0D * age);
        age *= age;

        return (int) (255.0D * age);
    }

    @Inject(
        method = "clearMessages",
        at = @At("HEAD")
    )
    private void clearChat(CallbackInfo ci) {
        this.chatMessages.clear();
    }

    @Overwrite
    public void addMessage(String message) {
        this.addMessage(Node.text(message));
    }

    @Override
    public void addMessage(Node node) {
        logChatMessage(node);
        if (node instanceof MutableNode mutable) {
            // Log what the message changes to as well; this may run on another thread.
            mutable.addListener(content -> logChatMessage(content));
        }

        var entry = new AC_ChatMessage(node, System.currentTimeMillis());
        entry.rebuild(this.minecraft.font, this.chatWidth);
        this.chatMessages.addFirst(entry);

        int bufferLimit = ((ExGameOptions) minecraft.options).getChatMessageBufferLimit();
        while (this.chatMessages.size() > bufferLimit) {
            this.chatMessages.removeLast();
        }
    }

    @Unique
    private static void logChatMessage(Node node) {
        var formatter = new AnsiFormatter();
        node.display(formatter);
        String message = formatter.toString();

        var exceptions = new ArrayList<Throwable>();
        node.visit(n -> {
            if (n instanceof ExceptionNode(Throwable exception)) {
                exceptions.add(exception);
            }
            return Node.Walk.CONTINUE;
        });
        if (exceptions.isEmpty()) {
            ACMod.CHAT_LOGGER.info(message);
            return;
        }
        // Each exception gets its own trace; the message is printed with the first.
        ACMod.CHAT_LOGGER.error(message, exceptions.getFirst());
        for (int i = 1; i < exceptions.size(); i++) {
            ACMod.CHAT_LOGGER.error("Another exception in the chat message above:", exceptions.get(i));
        }
    }

    @Unique
    private void renderOverlay(int x, int y, String name) {
        GL11.glDisable(GL11.GL_DEPTH_TEST);
        GL11.glDepthMask(false);
        GL11.glBlendFunc(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA);
        GL11.glColor4f(1.0F, 1.0F, 1.0F, 1.0F);
        GL11.glDisable(GL11.GL_ALPHA_TEST);
        GL11.glBindTexture(GL11.GL_TEXTURE_2D, this.minecraft.textures.loadTexture("/overlays/" + name));
        Tesselator ts = Tesselator.instance;
        ts.begin();
        ts.vertexUV(0.0D, y, -90.0D, 0.0D, 1.0D);
        ts.vertexUV(x, y, -90.0D, 1.0D, 1.0D);
        ts.vertexUV(x, 0.0D, -90.0D, 1.0D, 0.0D);
        ts.vertexUV(0.0D, 0.0D, -90.0D, 0.0D, 0.0D);
        ts.end();
        GL11.glDepthMask(true);
        GL11.glEnable(GL11.GL_DEPTH_TEST);
        GL11.glEnable(GL11.GL_ALPHA_TEST);
        GL11.glColor4f(1.0F, 1.0F, 1.0F, 1.0F);
    }

    @Override
    public ScriptUIContainer getScriptUI() {
        return this.scriptUI;
    }

    @Override
    public boolean getHudEnabled() {
        return this.hudEnabled;
    }

    @Override
    public void setHudEnabled(boolean value) {
        this.hudEnabled = value;
    }
}
