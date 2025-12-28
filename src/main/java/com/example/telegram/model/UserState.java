package com.example.telegram.model;

/**
 * Состояние пользователя в боте
 */
public enum UserState {
    MAIN_MENU,              // Главное меню
    WAITING_GROUP_SCHEDULE, // Ожидание номера группы для расписания
    WAITING_GROUP_EXAM,     // Ожидание номера группы для экзаменов
    SCHEDULE_MENU,          // Меню расписания
    EXAM_MENU               // Меню экзаменов
}

