import groovy.json.JsonOutput
import groovy.xml.XmlSlurper
import org.gradle.api.DefaultTask
import org.gradle.api.file.ConfigurableFileCollection
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.file.FileSystemOperations
import org.gradle.api.provider.MapProperty
import org.gradle.api.provider.Property
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.InputDirectory
import org.gradle.api.tasks.InputFiles
import org.gradle.api.tasks.OutputDirectory
import org.gradle.api.tasks.PathSensitive
import org.gradle.api.tasks.PathSensitivity
import org.gradle.api.tasks.TaskAction
import org.mozilla.javascript.Context

import javax.inject.Inject

/**
 * Runs the head scripts of each launcher template and writes the files they declare
 * to a directory named after the template.
 */
abstract class LauncherPackTask extends DefaultTask {

    @InputDirectory
    @PathSensitive(PathSensitivity.RELATIVE)
    abstract DirectoryProperty getRootDirectory();

    @InputFiles
    @PathSensitive(PathSensitivity.RELATIVE)
    abstract ConfigurableFileCollection getTemplateFiles();

    @Input
    abstract Property<String> getModVersion();

    /** Versions of the libraries the game is built with, by "group:module". */
    @Input
    abstract MapProperty<String, String> getLibraryVersions();

    @OutputDirectory
    abstract DirectoryProperty getOutputDirectory();

    @Inject
    abstract FileSystemOperations getFileSystem();

    @TaskAction
    void pack() {
        def outputDir = outputDirectory.get().asFile
        fileSystem.delete { it.delete(outputDir) }
        outputDir.mkdirs()

        // A script instead of a value in the Rhino scope, so that the templates also work in a browser.
        def build = [modVersion: modVersion.get(), libraryVersions: new TreeMap(libraryVersions.get())]
        new File(outputDir, "versions.js").setText("const BUILD = ${JsonOutput.prettyPrint(JsonOutput.toJson(build))};\n", "UTF-8")

        def parser = new XmlSlurper(false, false, true)
        try (def cx = Context.enter()) {
            for (def templateFile : templateFiles.files) {
                def scope = cx.initStandardObjects()

                for (def script in parser.parse(templateFile).head.script) {
                    def src = script.@src.text()
                    if (src.isEmpty()) {
                        cx.evaluateString(scope, script.text(), templateFile.toString(), 0, null)
                    } else {
                        def srcFile = rootDirectory.file(src).get().asFile
                        cx.evaluateString(scope, srcFile.getText("UTF-8"), srcFile.toString(), 1, null)
                    }
                }

                def packDir = new File(outputDir, templateFile.name - ".html")
                def packFiles = cx.evaluateString(scope,
                    "Array.from(files.entries()).map(e => [e[0].toString(), e[1].render()])", "files", 1, null) as List
                for (def entry in packFiles) {
                    def file = new File(packDir, entry[0].toString())
                    file.parentFile.mkdirs()
                    file.setText(entry[1].toString(), "UTF-8")
                }
            }
        }
    }
}
