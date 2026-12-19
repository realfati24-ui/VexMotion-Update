package com.vexmotion.project

fun testDoc(name: String = "A", id: String = "id-1") = ProjectDoc(
    id = id, name = name, width = 1920, height = 1080, fpsNum = 30,
    createdAt = 1_000, modifiedAt = 2_000,
)
