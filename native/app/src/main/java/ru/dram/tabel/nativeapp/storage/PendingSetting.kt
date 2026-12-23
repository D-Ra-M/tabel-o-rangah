package ru.dram.tabel.nativeapp.storage

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.PrimaryKey
import androidx.room.Query

@Entity
data class PendingSetting(@PrimaryKey val name: String, val value: String)

@Dao
interface PendingSettingsDao {
    @Insert
    fun stage(entries: List<PendingSetting>)

    @Query("SELECT * FROM PendingSetting")
    fun list(): List<PendingSetting>

    @Query("DELETE FROM PendingSetting")
    fun clear()
}
