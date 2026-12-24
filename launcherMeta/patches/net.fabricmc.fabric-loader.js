/**
 * @type {Component}
 */
const FabricLoader = {
    formatVersion: 1,
    libraries: [
        repos.fabric.lib("net.fabricmc:fabric-loader"),
        repos.fabric.lib("net.fabricmc:sponge-mixin"),

        repos.maven.lib("org.ow2.asm:asm"),
        repos.maven.lib("org.ow2.asm:asm-analysis"),
        repos.maven.lib("org.ow2.asm:asm-commons"),
        repos.maven.lib("org.ow2.asm:asm-tree"),
        repos.maven.lib("org.ow2.asm:asm-util"),
    ],
    mainClass: "net.fabricmc.loader.impl.launch.knot.KnotClient",
    name: "Fabric Loader",
    requires: [new RequireAny("babric.intermediary")],
    type: "release",
    uid: "net.fabricmc.fabric-loader",
    version: new Version(buildVersion("net.fabricmc:fabric-loader"))
};