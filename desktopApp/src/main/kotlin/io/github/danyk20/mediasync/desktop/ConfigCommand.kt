/*
 * Copyright 2026 The MediaSync Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package io.github.danyk20.mediasync.desktop

/** What `mediasync config` asks for. */
sealed interface ConfigRequest {
    /** Every setting that applies to this computer's role, one `key: value` line each. */
    data object Show : ConfigRequest

    /** Sets [key] to [value]; the keys and values are those [DesktopConfig] accepts. */
    data class Set(val key: String, val value: String) : ConfigRequest

    /** The folders this computer sends from. */
    data object FolderList : ConfigRequest

    data class FolderAdd(val path: String) : ConfigRequest

    data class FolderRemove(val path: String) : ConfigRequest

    /** Not a request: [message] says what the command takes. */
    data class Invalid(val message: String) : ConfigRequest
}

/** The grammar after `mediasync config`. */
object ConfigParser {
    fun parse(words: List<String>): ConfigRequest = when {
        words.isEmpty() -> ConfigRequest.Invalid(USAGE)

        words == listOf(SHOW) -> ConfigRequest.Show

        words.first() == SET -> if (words.size == SET_WORDS) {
            ConfigRequest.Set(words[1], words[2])
        } else {
            ConfigRequest.Invalid("config set needs a key and a value: mediasync config set <key> <value>")
        }

        words.first() == SOURCE_FOLDERS -> folders(words.drop(1))

        else -> ConfigRequest.Invalid("Unknown setting: ${words.first()}. Try mediasync config show")
    }

    private fun folders(args: List<String>): ConfigRequest = when (args.firstOrNull()) {
        LIST -> if (args.size == 1) ConfigRequest.FolderList else ConfigRequest.Invalid(FOLDERS_USAGE)
        ADD -> if (args.size == 2) ConfigRequest.FolderAdd(args[1]) else ConfigRequest.Invalid(FOLDERS_USAGE)
        REMOVE -> if (args.size == 2) ConfigRequest.FolderRemove(args[1]) else ConfigRequest.Invalid(FOLDERS_USAGE)
        else -> ConfigRequest.Invalid(FOLDERS_USAGE)
    }

    const val USAGE = "config needs: show, set <key> <value>, or source-folders list|add <path>|remove <path>"
    private const val FOLDERS_USAGE = "source-folders needs: list, add <path>, or remove <path>"
    private const val SHOW = "show"
    private const val SET = "set"
    private const val SET_WORDS = 3
    private const val SOURCE_FOLDERS = "source-folders"
    private const val LIST = "list"
    private const val ADD = "add"
    private const val REMOVE = "remove"
}
