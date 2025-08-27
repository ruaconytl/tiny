package com.example;

import groovy.json.JsonSlurper
import groovy.json.JsonOutput
import javax.imageio.ImageIO
import org.gradle.api.DefaultTask
import org.gradle.api.file.ConfigurableFileCollection
import org.gradle.api.tasks.*
import java.util.concurrent.*
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference

class CheckImageBitDepthTask extends DefaultTask {

    @InputFiles
    final ConfigurableFileCollection resDirs = project.files()

    @Input
    int minSize = 1

    @Input
    String baseUrl = ""

    String postToApi(String base64, String fileName) {
        def isJpeg = fileName.toLowerCase().endsWith(".jpg") || fileName.toLowerCase().endsWith(".jpeg")
        def url = new URL(baseUrl)
        def conn = (HttpURLConnection) url.openConnection()
        conn.setConnectTimeout(15_000)
        conn.setReadTimeout(15_000)
        conn.setRequestMethod("POST")
        conn.setDoOutput(true)
        conn.setRequestProperty("Content-Type", "application/json")

        def body = JsonOutput.toJson([ input: base64, is_jpeg: isJpeg ])
        conn.outputStream.withWriter("UTF-8") { it << body }

        int responseCode = conn.responseCode
        if (responseCode != 200) {
            throw new RuntimeException("Server returned ${responseCode}, msg=${conn.errorStream?.text} in file ${fileName}")
        }
        return conn.inputStream.text
    }

    @TaskAction
    def taskAction() {
        def files = []
        resDirs.files.each { dir ->
            if (!dir.exists()) return
                    dir.eachFileRecurse { file ->
                if (file.isFile() && file.name.matches(/.*\.(png)$/) && file.length() > minSize * 1024) {
                    try {
                        def img = ImageIO.read(file)
                        if (img != null && img.colorModel.pixelSize == 32) {
                            println "${file.name} add to process nek"
                            files << file
                        }
                    } catch (ignored) {}
                }
            }
        }

        println "==> Found ${files.size()} images > ${minSize}KB to process"

        def errors = Collections.synchronizedList([])
        def executor = Executors.newFixedThreadPool(5)
        def futures = []
        def filesSizeOld = new AtomicReference<BigDecimal>(0.0G)
        def filesSizeNew = new AtomicReference<BigDecimal>(0.0G)
        def fileCount   = new AtomicInteger(0)

        files.each { f ->
                futures << executor.submit {
            try {
                byte[] bytes = f.bytes
                String base64 = Base64.encoder.encodeToString(bytes)

                def responseText = postToApi(base64, f.name)
                def json = new JsonSlurper().parseText(responseText)

                if (json?.output?.url) {
                    def base64Data = json.output.url.replaceFirst("^data:image/[^;]+;base64,", "")
                    def decodedBytes = Base64.decoder.decode(base64Data)

                    def oldSize = (f.length() / 1024.0).setScale(2, BigDecimal.ROUND_HALF_UP)
                    filesSizeOld.getAndUpdate { v -> v + oldSize }

                    new FileOutputStream(f).withCloseable { it.write(decodedBytes) }

                    def newSize = (f.length() / 1024.0).setScale(2, BigDecimal.ROUND_HALF_UP)
                    filesSizeNew.getAndUpdate { v -> v + newSize }
                    fileCount.incrementAndGet()

                    println "==> Overwritten file: ${f.name} (oldSize=${oldSize} KB ==> newSize=${newSize} KB)"
                } else {
                    errors << "${f.name} -> No output.url in response"
                }
            } catch (Exception e) {
                errors << "${f.name} -> Exception: ${e.class.name} ${e.message}"
            }
        }
        }

        futures.each { it.get() }
        executor.shutdown()

        if (!errors.isEmpty()) {
            println "\n==== ERRORS SUMMARY ===="
            errors.each { println it }
        }
        if (filesSizeOld.get() > 0){
            println "==> Done Tiny - total: ${fileCount.get()} " +
                    "(oldSize=${filesSizeOld.get()} KB ==> newSize=${filesSizeNew.get()} KB  ==> " +
                    "${(1 - (filesSizeNew.get()/filesSizeOld.get()))*100} % )"
        } else {
            println "\n==== Không tối ưu được file nào ========="
        }
    }
}
