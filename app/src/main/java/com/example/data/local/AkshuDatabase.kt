package com.example.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.sqlite.db.SupportSQLiteDatabase
import com.example.domain.RoutineCategory
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

@Database(
    entities = [
        MessageEntity::class,
        RoutineEntity::class,
        CommandLogEntity::class,
        WeatherCacheEntity::class
    ],
    version = 1,
    exportSchema = false
)
abstract class AkshuDatabase : RoomDatabase() {
    abstract fun messageDao(): MessageDao
    abstract fun routineDao(): RoutineDao
    abstract fun commandLogDao(): CommandLogDao
    abstract fun weatherCacheDao(): WeatherCacheDao

    companion object {
        @Volatile
        private var INSTANCE: AkshuDatabase? = null

        private val seedScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

        fun getInstance(context: Context): AkshuDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    AkshuDatabase::class.java,
                    "akshu_offline.db"
                )
                    .addCallback(SeedCallback(context.applicationContext))
                    .fallbackToDestructiveMigration(dropAllTables = true)
                    .build()
                    .also { INSTANCE = it }
            }
        }

        private class SeedCallback(private val context: Context) : Callback() {
            override fun onCreate(db: SupportSQLiteDatabase) {
                super.onCreate(db)
                seedScope.launch {
                    val dao = getInstance(context).routineDao()
                    dao.insertAll(defaultRoutines())
                }
            }
        }

        private fun defaultRoutines(): List<RoutineEntity> = listOf(
            RoutineEntity(
                title = "Focus Sprint",
                description = "Starts a 25-minute Pomodoro timer offline.",
                triggerLabel = "MANUAL · OFFLINE",
                commandText = "Set timer for 25 minutes",
                category = RoutineCategory.FOCUS.name,
                isEnabled = true
            ),
            RoutineEntity(
                title = "Morning Briefing",
                description = "Checks cached or live local weather forecast.",
                triggerLabel = "MORNING · RETROFIT",
                commandText = "What's the weather?",
                category = RoutineCategory.MORNING.name,
                isEnabled = true
            ),
            RoutineEntity(
                title = "Night Quiet",
                description = "Lowers media volume to 15% and opens display settings.",
                triggerLabel = "BEDTIME · LOCAL",
                commandText = "Set volume to 15%",
                category = RoutineCategory.NIGHT.name,
                isEnabled = true
            ),
            RoutineEntity(
                title = "Torch Beacon",
                description = "Quickly toggles the device camera flashlight.",
                triggerLabel = "QUICK · HARDWARE",
                commandText = "Toggle flashlight",
                category = RoutineCategory.DEVICE.name,
                isEnabled = true
            ),
            RoutineEntity(
                title = "Resume Audio",
                description = "Dispatches media play/pause to the active player.",
                triggerLabel = "MEDIA · INTENT",
                commandText = "Play music",
                category = RoutineCategory.MEDIA.name,
                isEnabled = true
            )
        )
    }
}
