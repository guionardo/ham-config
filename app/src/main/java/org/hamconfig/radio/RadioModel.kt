package org.hamconfig.radio

enum class RadioModel(
    val id: String,
    val displayName: String,
) {
    BAOFENG_UV5R("uv5r", "Baofeng UV-5R"),
    RETE_VIS_RT85("rt85", "Retevis RT-85"),
}
