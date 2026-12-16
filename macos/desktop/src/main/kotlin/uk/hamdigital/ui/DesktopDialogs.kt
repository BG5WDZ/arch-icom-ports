// SPDX-License-Identifier: GPL-3.0-only
// ARCH-ICOM macOS port (modified from ARCH-ICOM by BG2GA, 2026-12); see LICENSE and NOTICE.md.
package uk.hamdigital.ui

import java.io.File
import javax.swing.JFileChooser
import javax.swing.filechooser.FileNameExtensionFilter

/** Native macOS file dialogs replacing Android's Storage Access Framework document pickers. */
internal object DesktopDialogs {
    /** Save [text] to a user-chosen file; returns null on success or the error message. */
    fun saveTextFile(defaultName: String, text: String): String? = try {
        val chooser = JFileChooser().apply {
            dialogTitle = "Save ADIF file"
            selectedFile = File(defaultName)
            fileFilter = FileNameExtensionFilter("ADIF log (*.adi, *.adif)", "adi", "adif", "txt")
        }
        if (chooser.showSaveDialog(null) != JFileChooser.APPROVE_OPTION) return null
        val file = chooser.selectedFile
        file.writeText(text, Charsets.UTF_8)
        null
    } catch (e: Exception) {
        e.message ?: e.toString()
    }

    /** Pick a text file; returns (name, text), or null when cancelled. */
    fun openTextFile(): Pair<String, String>? = try {
        val chooser = JFileChooser().apply {
            dialogTitle = "Open ADIF file"
            fileFilter = FileNameExtensionFilter("ADIF log (*.adi, *.adif, *.txt)", "adi", "adif", "txt")
        }
        if (chooser.showOpenDialog(null) != JFileChooser.APPROVE_OPTION) return null
        val file = chooser.selectedFile
        file.name to file.readText(Charsets.UTF_8)
    } catch (e: Exception) {
        null
    }
}
