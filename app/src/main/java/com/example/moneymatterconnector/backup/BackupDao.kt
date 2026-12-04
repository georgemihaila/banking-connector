package com.example.moneymatterconnector.backup

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import com.example.moneymatterconnector.data.AppTarget
import com.example.moneymatterconnector.data.CapturedNotification
import com.example.moneymatterconnector.data.MonitoredAppRecord
import com.example.moneymatterconnector.data.OutboxItem
import com.example.moneymatterconnector.data.ParseRuleRecord
import com.example.moneymatterconnector.data.RuleTarget
import com.example.moneymatterconnector.data.TransactionRecord

/**
 * Reads and replaces every table a backup carries. Rows keep their ids, so the links between them (a rule's picks, a
 * transaction's notification) still hold after a restore. Used inside one transaction, see [BackupManager].
 */
@Dao
abstract class BackupDao {
    @Query("SELECT * FROM monitored_app")
    abstract suspend fun apps(): List<MonitoredAppRecord>

    @Query("SELECT * FROM app_target")
    abstract suspend fun appTargets(): List<AppTarget>

    @Query("SELECT * FROM parse_rule")
    abstract suspend fun rules(): List<ParseRuleRecord>

    @Query("SELECT * FROM rule_target")
    abstract suspend fun ruleTargets(): List<RuleTarget>

    @Query("SELECT * FROM captured_notification")
    abstract suspend fun notifications(): List<CapturedNotification>

    @Query("SELECT * FROM transaction_record")
    abstract suspend fun transactions(): List<TransactionRecord>

    @Query("SELECT * FROM outbox")
    abstract suspend fun outbox(): List<OutboxItem>

    @Insert
    abstract suspend fun insertApps(rows: List<MonitoredAppRecord>)

    @Insert
    abstract suspend fun insertAppTargets(rows: List<AppTarget>)

    @Insert
    abstract suspend fun insertRules(rows: List<ParseRuleRecord>)

    @Insert
    abstract suspend fun insertRuleTargets(rows: List<RuleTarget>)

    @Insert
    abstract suspend fun insertNotifications(rows: List<CapturedNotification>)

    @Insert
    abstract suspend fun insertTransactions(rows: List<TransactionRecord>)

    @Insert
    abstract suspend fun insertOutbox(rows: List<OutboxItem>)

    /** Empties every table a backup carries. Children go before the rows they point to. */
    open suspend fun clearAll() {
        deleteOutbox()
        deleteTransactions()
        deleteNotifications()
        deleteRuleTargets()
        deleteRules()
        deleteAppTargets()
        deleteApps()
    }

    @Query("DELETE FROM outbox")
    abstract suspend fun deleteOutbox()

    @Query("DELETE FROM transaction_record")
    abstract suspend fun deleteTransactions()

    @Query("DELETE FROM captured_notification")
    abstract suspend fun deleteNotifications()

    @Query("DELETE FROM rule_target")
    abstract suspend fun deleteRuleTargets()

    @Query("DELETE FROM parse_rule")
    abstract suspend fun deleteRules()

    @Query("DELETE FROM app_target")
    abstract suspend fun deleteAppTargets()

    @Query("DELETE FROM monitored_app")
    abstract suspend fun deleteApps()
}
