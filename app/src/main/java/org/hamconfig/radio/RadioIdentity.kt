package org.hamconfig.radio

data class RadioIdentity(
    val model: RadioModel,
    val identHex: String,
    val firmwareLabel: String,
    val firmwareHex: String,
    val baseType: String,
    val isOriginalFirmware: Boolean?,
)
