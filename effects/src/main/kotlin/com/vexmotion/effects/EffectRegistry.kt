package com.vexmotion.effects

/** Daftar semua efek yang tersedia. Menambah efek baru = menambah [EffectDef] di [EffectCatalog]. */
object EffectRegistry {
    val all: List<EffectDef> get() = EffectCatalog.defs

    private val byId: Map<String, EffectDef> by lazy { EffectCatalog.defs.associateBy { it.id } }

    /** Kategori yang punya efek, sesuai urutan tampil di panel. */
    val categories: List<String> by lazy { EffectCatalog.categories.filter { c -> EffectCatalog.defs.any { it.category == c } } }

    fun inCategory(category: String): List<EffectDef> = EffectCatalog.defs.filter { it.category == category }

    fun get(type: String): EffectDef? = byId[type]

    /** Efek baru dengan nilai bawaan (tanpa parameter tersimpan). Null bila [type] tidak dikenal. */
    fun create(type: String, instanceId: String): EffectDoc? = get(type)?.let { EffectDoc(id = instanceId, type = type) }
}
