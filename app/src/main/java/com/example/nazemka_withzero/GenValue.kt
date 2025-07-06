package com.example.nazemka_withzero

import java.util.*

object GenValue {
    fun genValue(): ByteArray {
        val rand = Random()

        // Генерируем случайное число от 1 до 100
        val number = rand.nextInt(100) + 1

        // Преобразуем число в hex и затем в массив байтов
        val bytes = ByteArray(1)
        bytes[0] = number.toByte()

        return bytes
    }
}