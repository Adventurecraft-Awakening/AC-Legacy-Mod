/**
 * @param {string | URL} url
 * @constructor
 */
function URL(url) {
    if (url instanceof URL) {
        return url;
    }
    this.full = url.toString();

    this.toString = () => this.full;
    this.toJSON = () => this.full;
}

/**
 *
 * @param {string | URL} path
 * @constructor
 */
function File(path) {
    this.path = new URL(path);

    this.toString = () => this.path.toString();
    this.toJSON = () => this.path.toString();
}

/**
 *
 * @constructor
 */
function DataSource() {
}

/**
 *
 * @param {File} file
 * @constructor
 */
function FileSource(file) {
    DataSource.call(this);
    this.file = file;
}

/**
 *
 * @param {any} value
 * @constructor
 */
function JsonSource(value) {
    DataSource.call(this);
    this.value = value;

    this.render = () => JSON.stringify(this.value, null, 2);
}

/**
 *
 * @param {string} text
 * @constructor
 */
function TextSource(text) {
    DataSource.call(this);
    this.text = text;

    this.render = () => this.text;
}

/**
 * @param {"allow"} action
 * @param {string | {name: string}} os
 * @property {{name: string}} os
 * @constructor
 */
function AllowRule(action, os) {
    this.action = action;
    if (typeof os == "string") {
        this.os = {name: os};
    } else {
        this.os = os;
    }
}

/**
 *
 * @param {string | number | Version} value
 * @constructor
 */
function Version(value) {
    if (value instanceof Version) {
        return value;
    }
    this.value = value.toString();

    this.toString = () => this.value;
    this.toJSON = () => this.value;
}

/**
 *
 * @param {string} uid
 * @param {string | Version} suggests
 * @constructor
 */
function RequireSuggests(uid, suggests) {
    this.uid = uid;
    this.suggests = new Version(suggests);
}

/**
 *
 * @param {string} uid
 * @param {string | Version} equals
 * @constructor
 */
function RequireEquals(uid, equals) {
    this.uid = uid;
    this.equals = new Version(equals);
}

/**
 *
 * @param {string} uid
 * @constructor
 */
function RequireAny(uid) {
    this.uid = uid;
}

/**
 * @typedef {RequireEquals | RequireSuggests | RequireAny} Require
 */

/**
 * @param {string} module "group:module"
 * @returns {string} The version that the game is built with.
 */
function buildVersion(module) {
    const version = BUILD.libraryVersions[module];
    if (!version) {
        throw new Error(`${module} is not on the runtime classpath of the build`);
    }
    return version;
}

/**
 *
 * @param {string} name "group:module[:version[:classifier]]"; a missing or empty version is taken from the build.
 * @param {string | URL} url
 * @param {[AllowRule]} [rules]
 * @constructor
 */
function Library(name, url, rules) {
    const parts = name.split(":");
    parts[2] = parts[2] || buildVersion(`${parts[0]}:${parts[1]}`);
    this.name = parts.join(":");
    this.url = new URL(url);
    if (rules) {
        this.rules = rules;
    }
}

/**
 * A library that the pack brings along, as libraries/<module>-<version>.jar.
 * @param {string} name "group:module:version"
 * @constructor
 */
function BundledLibrary(name) {
    this.name = name;
    this["MMC-hint"] = "local";
}

/**
 * @typedef Component
 * @property {string} uid
 * @property {string} name
 * @property {Version} version
 *
 * @property {[Library]} libraries
 * @property {[Require]} [requires]
 * @property {boolean} [volatile]
 */

/**
 * @param {string | URL} url
 * @property {URL} url
 * @constructor
 */
function Repository(url) {
    this.url = new URL(url);

    /**
     * @param {string} name
     * @param {[AllowRule]} [rules]
     * @returns {Library}
     */
    this.lib = function (name, rules) {
        return new Library(name, this.url, rules);
    }
}

/**
 *
 * @param {Component} component
 * @param {{dependencyOnly?: boolean, important?: boolean}} [markers]
 * @constructor
 */
function CachedComponent(component, markers) {
    this.uid = component.uid;
    this.version = component.version;
    Object.assign(this, markers);

    this.cachedName = component.name;
    this.cachedVersion = component.version;
    this.cachedVolatile = component.volatile;
    this.cachedRequires = component.requires;
}

const repos = {
    fabric: new Repository("https://maven.fabricmc.net/"),
    jitpack: new Repository("https://jitpack.io/"),
    maven: new Repository("https://repo1.maven.org/maven2/")
};

/**
 *
 * @type {Map<string | URL, DataSource>}
 */
let files = new Map();
