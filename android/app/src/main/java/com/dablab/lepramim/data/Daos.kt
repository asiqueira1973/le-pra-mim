package com.dablab.lepramim.data

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

// DAOs. Telas nunca chamam DAO direto: só LibraryRepository (itens, sessões) e
// GenerationStore (gerações, trechos, gastos) escrevem (seção 7.5).

@Dao
interface ItemDao {
    @Query("SELECT * FROM item_biblioteca WHERE id = :id") suspend fun get(id: String): ItemBiblioteca?
    @Query("SELECT * FROM item_biblioteca WHERE arquivado = 0 ORDER BY criado_em DESC") suspend fun active(): List<ItemBiblioteca>
    @Query("SELECT * FROM item_biblioteca WHERE arquivado = 1 ORDER BY arquivado_em DESC") suspend fun archived(): List<ItemBiblioteca>
    @Query("SELECT url_origem FROM item_biblioteca WHERE url_origem IS NOT NULL") suspend fun sourceUrls(): List<String>
    @Insert(onConflict = OnConflictStrategy.ABORT) suspend fun insert(item: ItemBiblioteca)
    @Update suspend fun update(item: ItemBiblioteca)
    @Delete suspend fun delete(item: ItemBiblioteca)
    /** Muda a cada escrita em itens/gerações/trechos — as listas observam para recarregar. */
    @Query("SELECT COUNT(*) FROM item_biblioteca") fun countFlow(): Flow<Int>
}

@Dao
interface GenerationDao {
    @Query("SELECT * FROM geracao_audio WHERE id = :id") suspend fun get(id: String): GeracaoAudio?
    @Query("SELECT * FROM geracao_audio WHERE item_id = :itemId LIMIT 1") suspend fun forItem(itemId: String): GeracaoAudio?
    @Query("SELECT * FROM geracao_audio") suspend fun all(): List<GeracaoAudio>
    @Query("SELECT * FROM geracao_audio WHERE item_id IS NULL") suspend fun orphans(): List<GeracaoAudio>
    @Query("SELECT * FROM geracao_audio WHERE status IN (:statuses) ORDER BY iniciada_em ASC")
    suspend fun withStatus(statuses: List<String>): List<GeracaoAudio>
    @Query("SELECT COUNT(*) FROM geracao_audio WHERE item_id IS NOT NULL") suspend fun itemsWithAudioCount(): Int
    @Insert suspend fun insert(g: GeracaoAudio)
    @Update suspend fun update(g: GeracaoAudio)
    @Delete suspend fun delete(g: GeracaoAudio)
    @Query("DELETE FROM geracao_audio") suspend fun deleteAll()
}

@Dao
interface ChunkDao {
    @Query("SELECT * FROM trecho WHERE id = :id") suspend fun get(id: String): Trecho?
    @Query("SELECT * FROM trecho WHERE geracao_id = :gid ORDER BY ordem ASC") suspend fun forGeneration(gid: String): List<Trecho>
    @Query("SELECT arquivo_audio FROM trecho WHERE arquivo_audio IS NOT NULL") suspend fun allAudioFiles(): List<String>
    @Query("UPDATE trecho SET status = 'pendente' WHERE status = 'gerando'") suspend fun resetGenerating()
    @Insert suspend fun insertAll(chunks: List<Trecho>)
    @Update suspend fun update(t: Trecho)
}

@Dao
interface SessionDao {
    @Query("SELECT * FROM sessao_escuta WHERE item_id = :itemId AND dia = :dia LIMIT 1")
    suspend fun find(itemId: String, dia: Long): SessaoEscuta?
    @Query("SELECT * FROM sessao_escuta") suspend fun all(): List<SessaoEscuta>
    @Insert suspend fun insert(s: SessaoEscuta)
    @Update suspend fun update(s: SessaoEscuta)
}

@Dao
interface SpendDao {
    @Query("SELECT * FROM registro_gasto") suspend fun all(): List<RegistroGasto>
    @Insert suspend fun insert(r: RegistroGasto)
}
