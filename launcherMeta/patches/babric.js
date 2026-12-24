/**
 * The libraries that the modded game needs on top of vanilla.
 * @type {Component}
 */
const Babric = {
    formatVersion: 1,
    libraries: [
        new BundledLibrary(`dev.adventurecraft.awakening:log4j-config:${BUILD.modVersion}`),
        repos.maven.lib("org.slf4j:slf4j-api"),
        repos.maven.lib("org.apache.logging.log4j:log4j-slf4j18-impl"),
        repos.maven.lib("org.apache.logging.log4j:log4j-api"),
        repos.maven.lib("org.apache.logging.log4j:log4j-core"),

        repos.maven.lib("com.google.guava:guava"),
        repos.maven.lib("org.apache.commons:commons-lang3"),
        repos.maven.lib("it.unimi.dsi:fastutil-core"),
        repos.maven.lib("org.mozilla:rhino"),
        new Library("com.mojang:brigadier", "https://libraries.minecraft.net"),
    ],
    name: "Babric",
    order: 5,
    requires: [new RequireEquals("net.minecraft", "b1.7.3")],
    type: "release",
    uid: "babric",
    version: new Version("b1.7.3"),
    "+traits": [
        "noapplet"
    ],
};
