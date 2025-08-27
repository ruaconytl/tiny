package com.example;

import org.gradle.api.Plugin
import org.gradle.api.Project

class CheckImageBitDepthPlugin implements Plugin<Project> {
    @Override
    void apply(Project project) {
        project.tasks.register("checkImageBitDepth", CheckImageBitDepthTask) {
            // lấy toàn bộ res/assets từ root project + subprojects
            project.rootProject.allprojects.each { p ->
                def resDir1 = p.layout.projectDirectory.dir("src/main/res")
                def resDir2 = p.layout.projectDirectory.dir("src/main/assets")
                if (resDir1.asFile.exists()) resDirs.from(resDir1)
                if (resDir2.asFile.exists()) resDirs.from(resDir2)
            }
            minSize = 1
            baseUrl = "https://egxycyv2l7vhenjqtcha5q77ty0xyvym.lambda-url.ap-southeast-1.on.aws/"
        }
    }
}
