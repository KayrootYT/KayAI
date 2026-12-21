package com.kayai.assistant.voice

import android.content.Context
import ai.onnxruntime.NodeInfo
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import ai.onnxruntime.TensorInfo

/**
 * Opens each published graph one at a time and reports the real ONNX tensor
 * contract exposed by ONNX Runtime. This is a preflight diagnostic, not a
 * speech generator; the stateful sampling loop is implemented separately.
 */
object IndusPocketTtsGraphInspector {
    private val graphFiles = listOf(
        "text_conditioner.onnx",
        "flow_main_weight_int8.onnx",
        "flow_one_step.onnx",
        "mimi_decoder.onnx"
    )

    fun inspect(context: Context): String {
        if (!IndusPocketTtsAssets.isComplete(context)) {
            val missing = IndusPocketTtsAssets.assets
                .filterNot { it.isValid(IndusPocketTtsAssets.file(context, it)) }
                .joinToString { it.fileName }
            throw IllegalStateException("Indus model package is incomplete. Missing or invalid: $missing")
        }

        val environment = OrtEnvironment.getEnvironment()
        val report = StringBuilder()
        graphFiles.forEach { fileName ->
            val file = IndusPocketTtsAssets.file(
                context,
                IndusPocketTtsAssets.Asset(fileName, IndusPocketTtsAssets.assets.first { it.fileName == fileName }.bytes)
            )
            val options = OrtSession.SessionOptions()
            try {
                options.setIntraOpNumThreads(1)
                options.setInterOpNumThreads(1)
                environment.createSession(file.absolutePath, options).use { session ->
                    report.append(fileName).append('\n')
                    appendNodes(report, "  inputs", session.inputInfo)
                    appendNodes(report, "  outputs", session.outputInfo)
                }
            } finally {
                options.close()
            }
        }
        return report.toString().trim()
    }

    private fun appendNodes(
        report: StringBuilder,
        label: String,
        nodes: Map<String, NodeInfo>
    ) {
        report.append(label).append(':').append('\n')
        nodes.forEach { (name, node) ->
            val tensor = node.info as? TensorInfo
            val shape = tensor?.shape?.joinToString(prefix = "[", postfix = "]") ?: "non-tensor"
            report.append("    ").append(name).append(" ").append(shape).append('\n')
        }
    }
}
