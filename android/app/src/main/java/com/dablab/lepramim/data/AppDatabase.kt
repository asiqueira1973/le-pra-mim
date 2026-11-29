package com.dablab.lepramim.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverters

/**
 * Banco local (Room), equivalente ao SchemaV1 do iOS. Versão 1 publicada é imutável:
 * mudança vira versão 2 com Migration aditiva — nunca trocar tipo de coluna existente.
 */
@Database(
    entities = [ItemBiblioteca::class, GeracaoAudio::class, Trecho::class, SessaoEscuta::class, RegistroGasto::class],
    version = 1,
    exportSchema = true,
)
@TypeConverters(Converters::class)
abstract class AppDatabase : RoomDatabase() {
    abstract fun items(): ItemDao
    abstract fun generations(): GenerationDao
    abstract fun chunks(): ChunkDao
    abstract fun sessions(): SessionDao
    abstract fun spends(): SpendDao

    companion object {
        /** Abre o banco do app (arquivo `lepramim.db`). `inMemory` para testes. */
        fun open(context: Context, inMemory: Boolean = false): AppDatabase {
            val builder = if (inMemory) Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            else Room.databaseBuilder(context, AppDatabase::class.java, "lepramim.db")
            return builder.build()
        }
    }
}
