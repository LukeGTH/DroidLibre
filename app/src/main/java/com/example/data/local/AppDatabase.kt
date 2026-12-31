package com.example.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import com.example.domain.SnippetCategory
import kotlinx.coroutines.flow.Flow

object SeedSnippets {
    val initial: List<CommandSnippetEntity> = listOf(
        CommandSnippetEntity(
            title = "Modelo e Android",
            command = "getprop ro.product.model; getprop ro.build.version.release; getprop ro.build.fingerprint",
            description = "Exibe modelo, versão do Android e fingerprint da build.",
            category = SnippetCategory.ADB.name,
            isFavorite = true,
            isBuiltIn = true,
        ),
        CommandSnippetEntity(
            title = "Status da Bateria",
            command = "dumpsys battery",
            description = "Mostra nível, voltagem, temperatura e saúde da bateria.",
            category = SnippetCategory.ADB.name,
            isFavorite = true,
            isBuiltIn = true,
        ),
        CommandSnippetEntity(
            title = "Resolução e DPI",
            command = "wm size && wm density",
            description = "Consulta a resolução física e a densidade de pixels da tela.",
            category = SnippetCategory.SHELL.name,
            isBuiltIn = true,
        ),
        CommandSnippetEntity(
            title = "Espaço em Disco",
            command = "df -h /data /system",
            description = "Lista espaço livre e ocupado nas partições principais.",
            category = SnippetCategory.SHELL.name,
            isBuiltIn = true,
        ),
        CommandSnippetEntity(
            title = "Uso de Memória RAM",
            command = "cat /proc/meminfo | head -n 12",
            description = "Exibe memória total, livre e disponível do kernel Linux.",
            category = SnippetCategory.SHELL.name,
            isBuiltIn = true,
        ),
        CommandSnippetEntity(
            title = "Processos Ativos",
            command = "ps -A -o PID,USER,RSS,NAME | head -n 30",
            description = "Lista os primeiros 30 processos em execução e consumo de RAM.",
            category = SnippetCategory.SHELL.name,
            isBuiltIn = true,
        ),
        CommandSnippetEntity(
            title = "Apps de Terceiros",
            command = "pm list packages -3 -f",
            description = "Lista todos os aplicativos instalados pelo usuário e caminhos APK.",
            category = SnippetCategory.PACKAGES.name,
            isBuiltIn = true,
        ),
        CommandSnippetEntity(
            title = "Atividade em Foco",
            command = "dumpsys window | grep -E 'mCurrentFocus|mFocusedApp'",
            description = "Descobre qual app e Activity estão visíveis na tela agora.",
            category = SnippetCategory.PACKAGES.name,
            isBuiltIn = true,
        ),
        CommandSnippetEntity(
            title = "Limpar Caches (TRIM)",
            command = "sm fstrim",
            description = "Executa TRIM no armazenamento flash para otimizar I/O.",
            category = SnippetCategory.SHELL.name,
            isBuiltIn = true,
        ),
        CommandSnippetEntity(
            title = "Logcat de Erros",
            command = "logcat -d -v time *:E | tail -n 80",
            description = "Captura os últimos 80 erros e falhas críticas do sistema.",
            category = SnippetCategory.LOGS.name,
            isFavorite = true,
            isBuiltIn = true,
        ),
        CommandSnippetEntity(
            title = "Dump Kernel (dmesg)",
            command = "dmesg | tail -n 60",
            description = "Mostra mensagens recentes do kernel e drivers USB/SoC.",
            category = SnippetCategory.LOGS.name,
            isBuiltIn = true,
        ),
        CommandSnippetEntity(
            title = "IP e Interfaces Wi-Fi",
            command = "ip addr show wlan0",
            description = "Consulta endereço IP local, máscara e estado da interface wlan0.",
            category = SnippetCategory.ADB.name,
            isBuiltIn = true,
        ),
        CommandSnippetEntity(
            title = "Variáveis Fastboot",
            command = "getvar:all",
            description = "Lê todas as variáveis do bootloader (slot, unlock, max-download-size).",
            category = SnippetCategory.FASTBOOT.name,
            isFastboot = true,
            isFavorite = true,
            isBuiltIn = true,
        ),
        CommandSnippetEntity(
            title = "Slot Ativo (A/B)",
            command = "getvar:current-slot",
            description = "Verifica se o dispositivo inicializa no slot A ou B.",
            category = SnippetCategory.FASTBOOT.name,
            isFastboot = true,
            isBuiltIn = true,
        ),
        CommandSnippetEntity(
            title = "Status do Bootloader",
            command = "getvar:unlocked",
            description = "Confirma se o bootloader está desbloqueado (yes/no).",
            category = SnippetCategory.FASTBOOT.name,
            isFastboot = true,
            isBuiltIn = true,
        ),
        CommandSnippetEntity(
            title = "Checar Unlock Ability",
            command = "flashing get_unlock_ability",
            description = "Consulta se o OEM Unlocking está liberado para desbloqueio.",
            category = SnippetCategory.FASTBOOT.name,
            isFastboot = true,
            isBuiltIn = true,
        ),
        CommandSnippetEntity(
            title = "Wipe Cache Fastboot",
            command = "erase:cache",
            description = "Apaga a partição cache em dispositivos que possuem essa partição.",
            category = SnippetCategory.FASTBOOT.name,
            isFastboot = true,
            isDangerous = true,
            isBuiltIn = true,
        ),
        CommandSnippetEntity(
            title = "Partições Dinâmicas",
            command = "getvar:is-userspace",
            description = "Identifica se está no bootloader clássico ou Fastbootd (userspace).",
            category = SnippetCategory.OTA.name,
            isFastboot = true,
            isBuiltIn = true,
        ),
        CommandSnippetEntity(
            title = "Verificar Slot Pós-OTA",
            command = "getprop ro.boot.slot_suffix && getprop ro.build.display.id",
            description = "Confirma o slot ativo e versão da ROM após atualizar via OTA.",
            category = SnippetCategory.OTA.name,
            isBuiltIn = true,
        ),
        CommandSnippetEntity(
            title = "Checar Treble / VNDK",
            command = "getprop ro.treble.enabled && getprop ro.vndk.version",
            description = "Exibe suporte a Project Treble e versão VNDK (útil para GSI).",
            category = SnippetCategory.OTA.name,
            isBuiltIn = true,
        ),
    )
}

@Database(
    entities = [CommandSnippetEntity::class, CommandHistoryEntity::class],
    version = 1,
    exportSchema = false,
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun snippetDao(): SnippetDao
    abstract fun historyDao(): HistoryDao

    companion object {
        @Volatile
        private var instance: AppDatabase? = null

        fun getInstance(context: Context): AppDatabase {
            return instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    AppDatabase::class.java,
                    "droidlibre.db",
                ).build().also { instance = it }
            }
        }
    }
}

class LocalToolsRepository(
    private val snippetDao: SnippetDao,
    private val historyDao: HistoryDao,
) {
    val snippets: Flow<List<CommandSnippetEntity>> = snippetDao.observeAll()
    val history: Flow<List<CommandHistoryEntity>> = historyDao.observeRecent()

    suspend fun ensureSeeded() {
        if (snippetDao.count() == 0) {
            snippetDao.insertAll(SeedSnippets.initial)
        }
    }

    suspend fun saveSnippet(snippet: CommandSnippetEntity) {
        if (snippet.id == 0L) snippetDao.insert(snippet) else snippetDao.update(snippet)
    }

    suspend fun toggleFavorite(snippet: CommandSnippetEntity) {
        snippetDao.update(snippet.copy(isFavorite = !snippet.isFavorite))
    }

    suspend fun deleteSnippet(snippet: CommandSnippetEntity) {
        snippetDao.delete(snippet)
    }

    suspend fun recordHistory(
        command: String,
        targetLabel: String,
        protocol: String,
        outputPreview: String,
        success: Boolean,
    ) {
        historyDao.insert(
            CommandHistoryEntity(
                command = command,
                targetLabel = targetLabel,
                protocol = protocol,
                outputPreview = outputPreview.take(280),
                success = success,
            )
        )
    }

    suspend fun clearHistory() {
        historyDao.clearAll()
    }
}
