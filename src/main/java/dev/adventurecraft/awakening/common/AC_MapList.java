package dev.adventurecraft.awakening.common;

import dev.adventurecraft.awakening.ACMainThread;
import dev.adventurecraft.awakening.ACMod;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileReader;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

public class AC_MapList {

    private List<AC_MapInfo> maps = new ArrayList<>();
    private File mapDir;

    public AC_MapList() {
        this.mapDir = ACMainThread.getMapsDirectory();
        if (!this.mapDir.exists()) {
            this.mapDir.mkdirs();
        }

        this.findMaps();
    }

    public void findMaps() {
        this.maps.clear();

        File[] files = this.mapDir.listFiles();
        if (files == null) {
            return;
        }

        for (File file : files) {
            if (!file.isDirectory()) {
                continue;
            }

            String name = file.getName();
            var description = new ArrayList<String>();
            var descFile = new File(file, "description.txt");
            if (descFile.exists()) {
                try (var reader = new BufferedReader(new FileReader(descFile))) {
                    String line;
                    while ((line = reader.readLine()) != null) {
                        description.add(line.stripTrailing());
                    }
                }
                catch (IOException ex) {
                    ACMod.LOGGER.warn("Failed to read map description \"{}\".", descFile.getPath(), ex);
                }
            }

            this.maps.add(new AC_MapInfo(name, description, file));
        }
    }

    public List<AC_MapInfo> getMaps() {
        return this.maps;
    }
}
