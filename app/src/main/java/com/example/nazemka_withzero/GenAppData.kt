package com.example.nazemka_withzero

import java.text.SimpleDateFormat
import java.util.*
import java.util.concurrent.ThreadLocalRandom
import java.util.concurrent.TimeUnit

class GenAppDate {

    companion object {
        // Функция получения текущей даты и времени в формате байтов
        fun now(date: Date?): ByteArray {
            // Устанавливаем начальную дату
            val formatter = SimpleDateFormat("dd.MM.yyyy HH:mm", Locale.getDefault())
            val startDate = formatter.parse("01.01.2010 00:00")

            // Вычисляем разницу в минутах
            val minutesDiff = TimeUnit.MILLISECONDS.toMinutes(date!!.time - startDate.time).toInt()

            // Преобразуем значение в hex
            val hexValue = Integer.toHexString(minutesDiff)

            // Переворачиваем байты
            val bytes = hexValue.hexStringToByteArray().reversedArray()

            // Возвращаем байты
            return bytes
        }

        // Функция получения случайной даты и времени в рамках последнего месяца
        object AppDateTime {
            var dateLastPayment: Date? = null
            var dateLastUse: Date? = null
            var lastDay: Date? = null
        }

        // Генерация случайного времени в пределах последнего месяца
        fun generateMinutesFromDateTime() {
            generateMinutesFromDateTime(Calendar.getInstance().time)
        }


        // Генерация случайного времени от заданной даты
        fun generateMinutesFromDateTime(givenDate: Date) {
            val calendar = Calendar.getInstance()
            calendar.time = givenDate

            // Получаем количество минут в 10 днях
            val calendarMinus10 = Calendar.getInstance()
            calendarMinus10.time = givenDate
            calendarMinus10.add(Calendar.DAY_OF_YEAR, -10)
            val maxMinutes = TimeUnit.MILLISECONDS.toMinutes(calendar.timeInMillis - calendarMinus10.timeInMillis).toInt()

            var randomDate: Date
            do {
                // Генерируем случайное число между 0 и количеством минут в 10 днях
                val randomMinutes = ThreadLocalRandom.current().nextInt(0, maxMinutes + 1)

                //Записываем действие до окончания следующего дня
                val last_day = Calendar.getInstance()
                last_day.time = givenDate

                val midnightNextDay = Calendar.getInstance()
                midnightNextDay.time = givenDate
                midnightNextDay.add(Calendar.DAY_OF_YEAR, 2)
                midnightNextDay.set(Calendar.HOUR_OF_DAY, 0)
                midnightNextDay.set(Calendar.MINUTE, 0)
                midnightNextDay.set(Calendar.SECOND, 0)
                midnightNextDay.set(Calendar.MILLISECOND, 0)

                // Вычисляем разницу в миллисекундах между заданной датой и полуночью следующего дня
                val timeDiffMillis = midnightNextDay.timeInMillis - calendar.timeInMillis

                // Преобразуем разницу в минуты
                val toFinish = TimeUnit.MILLISECONDS.toMinutes(timeDiffMillis)

                last_day.add(Calendar.MINUTE, toFinish.toInt())

                AppDateTime.lastDay = last_day.time

                // Создаем дату и время в прошлом на основе случайного числа минут
                val randomCalendar = Calendar.getInstance()
                randomCalendar.time = givenDate
                randomCalendar.add(Calendar.MINUTE, -randomMinutes)

                randomDate = randomCalendar.time
            } while (randomCalendar.get(Calendar.HOUR_OF_DAY) < 6 && randomCalendar.get(Calendar.HOUR_OF_DAY) > 0 ||
                (randomCalendar.get(Calendar.HOUR_OF_DAY) == 0 && randomCalendar.get(Calendar.MINUTE) < 30))

            AppDateTime.dateLastPayment = randomDate

            // Генерируем случайное число между 0 и количеством минут от randomDate до данного времени
            val randomMinutesForLastUse = ThreadLocalRandom.current().nextInt(0, TimeUnit.MILLISECONDS.toMinutes(givenDate.time - randomDate.time).toInt() + 1)

            // Создаем дату и время на основе случайного числа минут
            val calendarForLastUse = Calendar.getInstance()
            calendarForLastUse.time = randomDate
            calendarForLastUse.add(Calendar.MINUTE,randomMinutesForLastUse)
            val dateLastUse = calendarForLastUse.time

            AppDateTime.dateLastUse = dateLastUse

        }


        // Вспомогательная функция для преобразования шестнадцатеричной строки в массив байтов
        private fun String.hexStringToByteArray() = chunked(2)
            .map { it.toInt(16).toByte() }
            .toByteArray()
    }
}