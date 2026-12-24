const AllowLinux = [
    new AllowRule("allow", "linux")
];
const AllowLinuxArm64 = [
    AllowLinux[0],
    new AllowRule("allow", "linux-arm64")
];

const AllowOsx = [
    new AllowRule("allow", "osx")
];
const AllowOsxArm64 = [
    AllowOsx[0],
    new AllowRule("allow", "osx-arm64")
];

const AllowWindows = [
    new AllowRule("allow", "windows")
];
const AllowWindowsArm64 = [
    AllowWindows[0],
    new AllowRule("allow", "windows-arm64")
];

/**
 * @param {string} module
 * @returns {[Library]} The module and its natives for every platform.
 */
function lwjgl(module) {
    const lib = (classifier, rules) => repos.maven.lib(`org.lwjgl:${module}::${classifier}`, rules);
    return [
        repos.maven.lib(`org.lwjgl:${module}`),
        lib("natives-linux", AllowLinux),
        lib("natives-linux-arm64", AllowLinuxArm64),
        lib("natives-macos", AllowOsx),
        lib("natives-macos-arm64", AllowOsxArm64),
        lib("natives-windows", AllowWindows),
        lib("natives-windows-x86", AllowWindows),
        lib("natives-windows-arm64", AllowWindowsArm64),
    ];
}

const LWJGL3Injector = (() => {
    const version = buildVersion("com.github.Adventurecraft-Awakening:AC-LWJGL3-Injector");
    const releases = "https://github.com/Adventurecraft-Awakening/AC-LWJGL3-Injector/releases/download";
    return {
        name: `com.github.Adventurecraft-Awakening:AC-LWJGL3-Injector:${version}`,
        // GitHub releases don't have the layout of a Maven repository.
        "MMC-absoluteUrl": `${releases}/${version}/AC-LWJGL3-Injector-${version}.jar`,
    };
})();

/**
 * @type {Component}
 */
const LWJGL3 = {
    formatVersion: 1,
    libraries: [
        LWJGL3Injector,
        ...lwjgl("lwjgl"),
        ...lwjgl("lwjgl-sdl"),
        ...lwjgl("lwjgl-openal"),
        ...lwjgl("lwjgl-opengl"),
        ...lwjgl("lwjgl-stb"),
    ],
    name: "LWJGL 3",
    order: -1,
    releaseTime: "2022-11-29T14:28:08+00:00",
    type: "release",
    uid: "org.lwjgl3",
    version: new Version(buildVersion("org.lwjgl:lwjgl")),
    volatile: true
};
