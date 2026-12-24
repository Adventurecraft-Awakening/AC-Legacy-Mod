/**
 * The libraries that Adventurecraft itself needs, on top of Babric's.
 * @type {Component}
 */
const Adventurecraft = {
    formatVersion: 1,
    libraries: [
        new BundledLibrary(`dev.adventurecraft.awakening:log4j-config:${BUILD.modVersion}`),

        repos.maven.lib("it.unimi.dsi:fastutil-core"),
        repos.maven.lib("org.mozilla:rhino"),
        new Library("com.mojang:brigadier", "https://libraries.minecraft.net"),
    ],
    name: "Adventurecraft",
    requires: [new RequireAny("net.fabricmc.fabric-loader")],
    type: "release",
    uid: "adventurecraft",
    version: new Version(BUILD.modVersion),
};
