package com.example.data.repository

import com.example.data.local.CommandLogDao
import com.example.data.local.CommandLogEntity
import com.example.data.local.MessageDao
import com.example.data.local.MessageEntity
import com.example.data.local.RoutineDao
import com.example.data.local.RoutineEntity
import com.example.domain.AssistantMessage
import com.example.domain.CommandLogItem
import com.example.domain.MessageSender
import com.example.domain.MessageSource
import com.example.domain.RoutineCategory
import com.example.domain.RoutineItem
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

class AssistantRepository(
    private val messageDao: MessageDao,
    private val routineDao: RoutineDao,
    private val commandLogDao: CommandLogDao
) {
    val messagesFlow: Flow<List<AssistantMessage>> =
        messageDao.observeAll().map { list -> list.map { it.toDomain() } }

    val routinesFlow: Flow<List<RoutineItem>> =
        routineDao.observeAll().map { list -> list.map { it.toDomain() } }

    val commandLogsFlow: Flow<List<CommandLogItem>> =
        commandLogDao.observeAll().map { list -> list.map { it.toDomain() } }

    val pendingSyncCountFlow: Flow<Int> = messageDao.observePendingCount()
    val messageCountFlow: Flow<Int> = messageDao.observeCount()
    val routineCountFlow: Flow<Int> = routineDao.observeCount()
    val logCountFlow: Flow<Int> = commandLogDao.observeCount()

    suspend fun saveMessage(
        sender: MessageSender,
        text: String,
        source: MessageSource,
        actionLabel: String? = null,
        isPendingSync: Boolean = false
    ): Long {
        return messageDao.insert(
            MessageEntity(
                sender = sender.name,
                text = text,
                source = source.name,
                actionLabel = actionLabel,
                isPendingSync = isPendingSync,
                timestamp = System.currentTimeMillis()
            )
        )
    }

    suspend fun updateMessage(
        id: Long,
        text: String,
        source: MessageSource,
        actionLabel: String? = null,
        isPendingSync: Boolean = false
    ) {
        messageDao.updateMessage(id, text, source.name, actionLabel, isPendingSync)
    }

    suspend fun getPendingOfflineMessages(): List<AssistantMessage> {
        return messageDao.getPendingOfflineMessages().map { it.toDomain() }
    }

    suspend fun addRoutine(
        title: String,
        description: String,
        triggerLabel: String,
        commandText: String,
        category: RoutineCategory
    ): Long {
        return routineDao.insert(
            RoutineEntity(
                title = title.trim(),
                description = description.trim(),
                triggerLabel = triggerLabel.trim().ifBlank { "MANUAL · LOCAL" },
                commandText = commandText.trim(),
                category = category.name,
                isEnabled = true
            )
        )
    }

    suspend fun setRoutineEnabled(id: Long, enabled: Boolean) {
        routineDao.setEnabled(id, enabled)
    }

    suspend fun markRoutineRun(id: Long) {
        routineDao.markRun(id, System.currentTimeMillis())
    }

    suspend fun deleteRoutine(id: Long) {
        routineDao.deleteById(id)
    }

    suspend fun logCommand(
        command: String,
        result: String,
        executionMode: String,
        success: Boolean
    ) {
        commandLogDao.insert(
            CommandLogEntity(
                command = command,
                result = result,
                executionMode = executionMode,
                success = success,
                timestamp = System.currentTimeMillis()
            )
        )
    }

    suspend fun pruneOldLogs(days: Int = 30): Int {
        val cutoff = System.currentTimeMillis() - (days * 24L * 60L * 60L * 1000L)
        return commandLogDao.pruneOlderThan(cutoff)
    }

    suspend fun clearHistory() {
        messageDao.clearAll()
        commandLogDao.clearAll()
    }
}
