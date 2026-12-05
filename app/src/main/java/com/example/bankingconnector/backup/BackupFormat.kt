package com.example.bankingconnector.backup

import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

/** The name and version every backup file carries, and the names the app gives new files. */
object BackupFormat {
    /** Written to every file, so a file that is not a backup is recognised before anything else is read. */
    const val NAME = "moneymatter-connector-backup"

    /**
     * The layout version. Restore accepts versions up to this one and refuses newer files. Bump it when the layout
     * changes in a way an older app cannot read.
     */
    const val VERSION = 1

    /** The start of every backup file name, on the phone and in Drive. */
    const val FILE_PREFIX = "banking-connector-backup-"

    private val NAME_TIME: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyyMMdd-HHmm")

    /** The name the save dialog suggests, for example banking-connector-backup-20261204-2135.json. */
    fun defaultFileName(now: LocalDateTime): String = FILE_PREFIX + now.format(NAME_TIME) + ".json"

    /** Infix in the name of every daily backup, so the Drive copies made by the daily job can be told apart. */
    const val AUTO_INFIX = "auto-"

    /** The shortest password accepted for an encrypted backup. Shared by the backup screen and the daily job. */
    const val MIN_PASSWORD = 8

    /** The name of a daily backup, for example banking-connector-backup-auto-20261205-0300.json. */
    fun autoFileName(now: LocalDateTime): String = FILE_PREFIX + AUTO_INFIX + now.format(NAME_TIME) + ".json"

    /** True for a name made by the daily job. */
    fun isAutoFileName(name: String): Boolean = name.startsWith(FILE_PREFIX + AUTO_INFIX)
}

/** Why a backup could not be read or restored. Each reason has its own message in the backup screen. */
class BackupException(val reason: Reason, cause: Throwable? = null) : Exception(reason.name, cause) {
    enum class Reason {
        /** The file is not a backup made by this app. */
        NOT_A_BACKUP,

        /** The file was made by a newer version of the app. */
        NEWER_VERSION,

        /** The file is damaged, or holds a value this version does not understand. */
        DAMAGED,

        /** The file is encrypted and no password was given. */
        PASSWORD_REQUIRED,

        /** The password is wrong, or the file was changed after it was made. Both fail the same check. */
        WRONG_PASSWORD,
    }
}
