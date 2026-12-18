package ru.dram.tabel.nativeapp

enum class Appearance {
    System,
    Light,
    Dark;

    fun isDark(systemDark: Boolean): Boolean = when (this) {
        System -> systemDark
        Light -> false
        Dark -> true
    }

    companion object {
        fun read(value: String?): Appearance = entries.firstOrNull { it.name == value } ?: System
    }
}
