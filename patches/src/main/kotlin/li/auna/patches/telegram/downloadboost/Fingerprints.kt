package li.auna.patches.telegram.downloadboost

import app.revanced.patcher.patch.BytecodePatchContext
import com.android.tools.smali.dexlib2.iface.Method
import com.android.tools.smali.dexlib2.iface.instruction.WideLiteralInstruction

internal const val BIG_CHUNK_SIZE = 0x80000L
private const val SMALL_CHUNK_SIZE = 0x20000L
private const val DEFAULT_MAX_FILE_SIZE = 0x7d000000L

/**
 * FileLoadOperation.updateParams() has R8-obfuscated class, method and field names.
 * Identify it by the combination of both chunk sizes and the maximum file size.
 */
internal fun BytecodePatchContext.findUpdateParamsMethods(): List<Method> =
    classDefs.flatMap { classDef ->
        classDef.methods.filter { method ->
            if (method.returnType != "V" || method.parameterTypes.isNotEmpty()) return@filter false

            val literals = method.implementation?.instructions
                ?.mapNotNull { (it as? WideLiteralInstruction)?.wideLiteral }
                ?.toSet()
                ?: return@filter false

            literals.containsAll(listOf(BIG_CHUNK_SIZE, SMALL_CHUNK_SIZE, DEFAULT_MAX_FILE_SIZE))
        }
    }
