/**
 * @type {Component}
 */
const Minecraft = {
    assetIndex: {
        id: "pre-1.6",
        sha1: "3d8e55480977e32acd9844e545177e69a52f594b",
        size: 74091,
        totalSize: 49505710,
        url: "https://launchermeta.mojang.com/v1/packages/3d8e55480977e32acd9844e545177e69a52f594b/pre-1.6.json"
    },
    assets: "pre-1.6",
    compatibleJavaMajors: [
        25
    ],
    downloads: {
        client: {
            sha1: "43db9b498cb67058d2e12d394e6507722e71bb45",
            size: 1465375,
            url: "https://launcher.mojang.com/v1/objects/43db9b498cb67058d2e12d394e6507722e71bb45/client.jar"
        }
    },
    complianceLevel: 0,
    libraries: [],
    id: "b1.7.3",
    formatVersion: 1,
    minecraftArguments: "--username ${auth_player_name} --version ${version_name} --gameDir ${game_directory} --assetsDir ${assets_root} --assetIndex ${assets_index_name} --uuid ${auth_uuid} --accessToken ${auth_access_token} --userProperties ${user_properties} --userType ${user_type} --glDebugContext",
    name: "Minecraft with LWJGL3",
    order: -2,
    releaseTime: "2011-07-07T22:00:00+00:00",
    requires: [new RequireSuggests("org.lwjgl3", buildVersion("org.lwjgl:lwjgl"))],
    type: "old_beta",
    uid: "net.minecraft",
    version: new Version("b1.7.3"),
    "+traits": [
        "FirstThreadOnMacOS"
    ],
};