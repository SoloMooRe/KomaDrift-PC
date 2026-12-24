package com.mangaflow.app.data.local

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.awt.Desktop
import java.awt.EventQueue
import java.io.File
import javax.swing.JFileChooser
import javax.swing.UIManager

/**
 * Resolves Windows/Desktop application directories for KomaDrift PC.
 * Supports changing the data & downloads directory at runtime, persisted in a
 * tiny pointer file under %APPDATA%\KomaDriftPC\data_root.txt.
 */
object AppPaths {
    val defaultDataDir: File by lazy {
        val appData = System.getenv("APPDATA")?.takeIf { it.isNotBlank() }
        val base = if (appData != null) {
            File(appData, "KomaDriftPC")
        } else {
            File(System.getProperty("user.home"), ".komadrift-pc")
        }
        base.apply { mkdirs() }
    }

    private val pointerFile: File
        get() = File(defaultDataDir, "data_root.txt")

    private fun resolveInitialDataDir(): File {
        return try {
            if (pointerFile.exists()) {
                val raw = pointerFile.readText(Charsets.UTF_8).trim()
                if (raw.isNotBlank()) {
                    val dir = File(raw)
                    if (dir.exists() || dir.mkdirs()) {
                        return dir
                    }
                }
            }
            defaultDataDir
        } catch (_: Throwable) {
            defaultDataDir
        }
    }

    private val _dataDirFlow = MutableStateFlow(resolveInitialDataDir())
    val dataDirFlow: StateFlow<File> = _dataDirFlow.asStateFlow()

    val dataDir: File
        get() = _dataDirFlow.value.apply { mkdirs() }

    val isCustomDataDir: Boolean
        get() = runCatching {
            dataDir.canonicalFile != defaultDataDir.canonicalFile
        }.getOrDefault(false)

    val cacheDir: File
        get() {
            val base = if (isCustomDataDir) {
                File(dataDir, "cache")
            } else {
                val localAppData = System.getenv("LOCALAPPDATA")?.takeIf { it.isNotBlank() }
                if (localAppData != null) {
                    File(localAppData, "KomaDriftPC/cache")
                } else {
                    File(dataDir, "cache")
                }
            }
            return base.apply { mkdirs() }
        }

    val downloadsDir: File
        get() = File(dataDir, "manga_downloads").apply { mkdirs() }

    val imageCacheDir: File
        get() = File(cacheDir, "image_cache").apply { mkdirs() }

    val updatesDir: File
        get() = File(cacheDir, "updates").apply { mkdirs() }

    val databaseFile: File
        get() = File(dataDir, "komadrift.db")

    val prefsFile: File
        get() = File(dataDir, "preferences.json")

    val cookiesFile: File
        get() = File(dataDir, "cookies.json")

    fun setDataDirPointer(newDir: File) {
        newDir.mkdirs()
        val isDefault = runCatching { newDir.canonicalFile == defaultDataDir.canonicalFile }.getOrDefault(false)
        if (isDefault) {
            if (pointerFile.exists()) pointerFile.delete()
        } else {
            defaultDataDir.mkdirs()
            pointerFile.writeText(newDir.absolutePath, Charsets.UTF_8)
        }
        _dataDirFlow.value = newDir
    }

    fun copyDirectoryContents(srcDir: File, dstDir: File) {
        if (!srcDir.exists() || !srcDir.isDirectory) return
        val srcCanonical = runCatching { srcDir.canonicalFile }.getOrDefault(srcDir)
        val dstCanonical = runCatching { dstDir.canonicalFile }.getOrDefault(dstDir)
        if (srcCanonical == dstCanonical) return
        dstDir.mkdirs()
        srcDir.listFiles()?.forEach { child ->
            val target = File(dstDir, child.name)
            if (child.isDirectory) {
                copyDirectoryContents(child, target)
            } else {
                child.copyTo(target, overwrite = true)
            }
        }
    }

    fun openInFileManager(dir: File): Boolean {
        return try {
            dir.mkdirs()
            if (Desktop.isDesktopSupported()) {
                Desktop.getDesktop().open(dir)
                true
            } else {
                false
            }
        } catch (_: Throwable) {
            try {
                ProcessBuilder("explorer.exe", dir.absolutePath).start()
                true
            } catch (_: Throwable) {
                false
            }
        }
    }

    /**
     * Shows a native Windows folder chooser dialog using PowerShell Shell.Application / FolderBrowserDialog,
     * falling back to Swing JFileChooser with system look & feel.
     */
    fun chooseFolderDialog(initialDir: File = dataDir): File? {
        // Native Windows modern folder dialog via Swing system L&F or PowerShell IFileOpenDialog
        try {
            val escaped = initialDir.absolutePath.replace("'", "''")
            val psScript = """
                Add-Type -AssemblyName System.Windows.Forms
                ${'$'}dlg = New-Object System.Windows.Forms.FolderBrowserDialog
                ${'$'}dlg.Description = 'Выберите папку для данных и загрузок KomaDrift PC'
                ${'$'}dlg.UseDescriptionForTitle = ${'$'}true
                ${'$'}dlg.ShowNewFolderButton = ${'$'}true
                if (Test-Path '$escaped') { ${'$'}dlg.SelectedPath = '$escaped' }
                ${'$'}owner = New-Object System.Windows.Forms.Form
                ${'$'}owner.TopMost = ${'$'}true
                if (${'$'}dlg.ShowDialog(${'$'}owner) -eq [System.Windows.Forms.DialogResult]::OK) {
                    [Console]::OutputEncoding = [System.Text.Encoding]::UTF8
                    Write-Output ${'$'}dlg.SelectedPath
                }
                ${'$'}owner.Dispose()
                ${'$'}dlg.Dispose()
            """.trimIndent()
            val proc = ProcessBuilder(
                "powershell.exe",
                "-NoProfile",
                "-STA",
                "-Command",
                psScript
            ).redirectErrorStream(true).start()
            val output = proc.inputStream.bufferedReader(Charsets.UTF_8).readText().trim()
            val code = proc.waitFor()
            if (code == 0 && output.isNotBlank()) {
                val chosen = File(output.lines().last().trim())
                if (chosen.exists() || chosen.mkdirs()) return chosen
            }
            if (code == 0 && output.isBlank()) {
                return null // User clicked Cancel
            }
        } catch (_: Throwable) {
        }

        // Fallback to Swing JFileChooser
        var selected: File? = null
        val task = Runnable {
            try {
                UIManager.setLookAndFeel(UIManager.getSystemLookAndFeelClassName())
            } catch (_: Throwable) {
            }
            val chooser = JFileChooser(initialDir).apply {
                dialogTitle = "Выберите папку для данных и загрузок KomaDrift PC"
                fileSelectionMode = JFileChooser.DIRECTORIES_ONLY
                isAcceptAllFileFilterUsed = false
            }
            if (chooser.showOpenDialog(null) == JFileChooser.APPROVE_OPTION) {
                selected = chooser.selectedFile
            }
        }
        if (EventQueue.isDispatchThread()) {
            task.run()
        } else {
            EventQueue.invokeAndWait(task)
        }
        return selected
    }

    fun saveFileDialog(
        defaultFileName: String,
        filterDescription: String,
        extension: String,
        initialDir: File = dataDir
    ): File? {
        try {
            val dirEsc = initialDir.absolutePath.replace("'", "''")
            val nameEsc = defaultFileName.replace("'", "''")
            val filterEsc = filterDescription.replace("'", "''")
            val extEsc = extension.replace("'", "''")
            val psScript = """
                Add-Type -AssemblyName System.Windows.Forms
                ${'$'}dlg = New-Object System.Windows.Forms.SaveFileDialog
                ${'$'}dlg.Title = 'Экспорт библиотеки KomaDrift PC'
                ${'$'}dlg.InitialDirectory = '$dirEsc'
                ${'$'}dlg.FileName = '$nameEsc'
                ${'$'}dlg.Filter = '$filterEsc|Все файлы (*.*)|*.*'
                ${'$'}dlg.DefaultExt = '$extEsc'
                ${'$'}dlg.AddExtension = ${'$'}true
                ${'$'}owner = New-Object System.Windows.Forms.Form
                ${'$'}owner.TopMost = ${'$'}true
                if (${'$'}dlg.ShowDialog(${'$'}owner) -eq [System.Windows.Forms.DialogResult]::OK) {
                    [Console]::OutputEncoding = [System.Text.Encoding]::UTF8
                    Write-Output ${'$'}dlg.FileName
                }
                ${'$'}owner.Dispose()
                ${'$'}dlg.Dispose()
            """.trimIndent()
            val proc = ProcessBuilder(
                "powershell.exe",
                "-NoProfile",
                "-STA",
                "-Command",
                psScript
            ).redirectErrorStream(true).start()
            val output = proc.inputStream.bufferedReader(Charsets.UTF_8).readText().trim()
            val code = proc.waitFor()
            if (code == 0 && output.isNotBlank()) {
                return File(output.lines().last().trim())
            }
            if (code == 0 && output.isBlank()) {
                return null
            }
        } catch (_: Throwable) {
        }

        var selected: File? = null
        val task = Runnable {
            try {
                UIManager.setLookAndFeel(UIManager.getSystemLookAndFeelClassName())
            } catch (_: Throwable) {
            }
            val chooser = JFileChooser(initialDir).apply {
                dialogTitle = "Экспорт библиотеки KomaDrift PC"
                selectedFile = File(initialDir, defaultFileName)
            }
            if (chooser.showSaveDialog(null) == JFileChooser.APPROVE_OPTION) {
                selected = chooser.selectedFile
            }
        }
        if (EventQueue.isDispatchThread()) {
            task.run()
        } else {
            EventQueue.invokeAndWait(task)
        }
        return selected
    }

    fun openFileDialog(
        title: String = "Выберите файл для импорта",
        filterDescription: String = "JSON файлы (*.json)|*.json",
        initialDir: File = dataDir
    ): File? {
        try {
            val dirEsc = initialDir.absolutePath.replace("'", "''")
            val titleEsc = title.replace("'", "''")
            val filterEsc = filterDescription.replace("'", "''")
            val psScript = """
                Add-Type -AssemblyName System.Windows.Forms
                ${'$'}dlg = New-Object System.Windows.Forms.OpenFileDialog
                ${'$'}dlg.Title = '$titleEsc'
                ${'$'}dlg.InitialDirectory = '$dirEsc'
                ${'$'}dlg.Filter = '$filterEsc|Все файлы (*.*)|*.*'
                ${'$'}owner = New-Object System.Windows.Forms.Form
                ${'$'}owner.TopMost = ${'$'}true
                if (${'$'}dlg.ShowDialog(${'$'}owner) -eq [System.Windows.Forms.DialogResult]::OK) {
                    [Console]::OutputEncoding = [System.Text.Encoding]::UTF8
                    Write-Output ${'$'}dlg.FileName
                }
                ${'$'}owner.Dispose()
                ${'$'}dlg.Dispose()
            """.trimIndent()
            val proc = ProcessBuilder(
                "powershell.exe",
                "-NoProfile",
                "-STA",
                "-Command",
                psScript
            ).redirectErrorStream(true).start()
            val output = proc.inputStream.bufferedReader(Charsets.UTF_8).readText().trim()
            val code = proc.waitFor()
            if (code == 0 && output.isNotBlank()) {
                return File(output.lines().last().trim())
            }
            if (code == 0 && output.isBlank()) {
                return null
            }
        } catch (_: Throwable) {
        }

        var selected: File? = null
        val task = Runnable {
            try {
                UIManager.setLookAndFeel(UIManager.getSystemLookAndFeelClassName())
            } catch (_: Throwable) {
            }
            val chooser = JFileChooser(initialDir).apply {
                dialogTitle = title
            }
            if (chooser.showOpenDialog(null) == JFileChooser.APPROVE_OPTION) {
                selected = chooser.selectedFile
            }
        }
        if (EventQueue.isDispatchThread()) {
            task.run()
        } else {
            EventQueue.invokeAndWait(task)
        }
        return selected
    }
}
