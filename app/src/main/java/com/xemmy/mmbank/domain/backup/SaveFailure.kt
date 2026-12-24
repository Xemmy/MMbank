package com.xemmy.mmbank.domain.backup

import com.xemmy.mmbank.ui.util.Say
import java.io.FileNotFoundException
import java.io.IOException

/** The place a file should go to doesn't open: the storage app gives nothing to write to. */
class PlaceGoneException : IOException("The chosen document can't be opened for writing")

/** The automatic backup has no folder or no password to work with. */
class BackupNotSetUpException : IllegalStateException("Folder or password missing")

/**
 * Why a file couldn't be saved, in words that say what to do (0.202.1). The storage app's own text
 * ("write failed: ENOSPC (No space left on device)") goes to the error log only.
 */
enum class SaveFailure {
    NO_SPACE,
    NO_ACCESS,
    PLACE_GONE,
    NOT_SET_UP,
    OTHER;

    fun text(say: Say = Say.English): String = when (this) {
        NO_SPACE -> say("save_failed_space", "There isn't enough free space. Free some up, or choose another place.")
        NO_ACCESS -> say("save_failed_access", "MMbank isn't allowed to write there. Choose the place again.")
        PLACE_GONE -> say("save_failed_gone", "The place you chose can't be opened any more. Choose another one.")
        NOT_SET_UP -> say("save_failed_setup", "The folder or the password is missing. Switch it off and on again.")
        OTHER -> say("save_failed_other", "Try again, or choose another place.")
    }

    companion object {
        /** The first cause that says something; a "no space" inside another failure still means no space. */
        fun of(error: Throwable): SaveFailure {
            val causes = generateSequence(error) { it.cause }.take(MAX_CAUSES).toList()
            fun says(vararg words: String) = causes.any { e -> words.any { e.message.orEmpty().contains(it, ignoreCase = true) } }
            return when {
                causes.any { it is BackupNotSetUpException } -> NOT_SET_UP
                says("ENOSPC", "No space left", "EDQUOT") -> NO_SPACE
                causes.any { it is SecurityException } || says("EACCES", "EPERM", "Permission denied") -> NO_ACCESS
                causes.any { it is PlaceGoneException || it is FileNotFoundException } || says("ENOENT") -> PLACE_GONE
                else -> OTHER
            }
        }

        /** What was stored about an earlier try; text from before 0.202.1 isn't one of the names. */
        fun fromStored(name: String): SaveFailure = entries.firstOrNull { it.name == name } ?: OTHER

        private const val MAX_CAUSES = 8
    }
}
