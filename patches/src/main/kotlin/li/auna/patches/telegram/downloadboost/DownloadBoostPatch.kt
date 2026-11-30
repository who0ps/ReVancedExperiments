package li.auna.patches.telegram.downloadboost

import app.revanced.patcher.*
import app.revanced.patcher.extensions.ExternalLabel
import app.revanced.patcher.extensions.addInstructionsWithLabels
import app.revanced.patcher.extensions.getInstruction
import app.revanced.patcher.patch.PatchException
import app.revanced.patcher.patch.bytecodePatch
import com.android.tools.smali.dexlib2.iface.instruction.OffsetInstruction
import com.android.tools.smali.dexlib2.iface.instruction.WideLiteralInstruction

@Suppress("unused")
val downloadBoostPatch = bytecodePatch(
    name = "Download Speed Boost",
    description = "Boosts download speed",
) {
    compatibleWith(
        "org.telegram.messenger",
        "org.telegram.messenger.web",
        "uz.unnarsx.cherrygram"
    )

    apply {
        val candidates = findUpdateParamsMethods()
        if (candidates.size != 1) {
            throw PatchException(
                "Download Speed Boost: expected one FileLoadOperation.updateParams() method, found ${candidates.size}"
            )
        }

        val candidate = candidates.single()
        val method = firstClassDef(candidate.definingClass).methods.single {
            it.name == candidate.name && it.returnType == "V" && it.parameterTypes.isEmpty()
        }

        val instructions = method.implementation!!.instructions.toList()
        val firstBranchIndex = instructions.indexOfFirst { it is OffsetInstruction }
        val boostIndex = instructions.indexOfFirst {
            (it as? WideLiteralInstruction)?.wideLiteral == BIG_CHUNK_SIZE
        }
        if (firstBranchIndex < 0 || boostIndex <= firstBranchIndex) {
            throw PatchException("Download Speed Boost: unexpected updateParams() control flow")
        }

        // Skip the conditions and always take Telegram's own boosted branch
        // (512 KiB chunks, eight requests). The story override that follows is kept.
        method.addInstructionsWithLabels(
            firstBranchIndex,
            "goto/16 :boost",
            ExternalLabel("boost", method.getInstruction(boostIndex)),
        )
    }
}
