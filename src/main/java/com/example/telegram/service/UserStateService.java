package com.example.telegram.service;

import com.example.telegram.model.UserState;
import org.springframework.stereotype.Service;

import java.util.HashMap;
import java.util.Map;

//состояние пользователей
@Service
public class UserStateService {
    
    // Хранилище состояний пользователей
    private final Map<Long, UserState> userStates = new HashMap<>();
    
    // Хранилище номеров групп
    private final Map<Long, String> userGroups = new HashMap<>();

    public UserState getUserState(Long chatId) {
        return userStates.getOrDefault(chatId, UserState.MAIN_MENU);
    }

    public void setUserState(Long chatId, UserState state) {
        userStates.put(chatId, state);
    }

    public String getUserGroup(Long chatId) {
        return userGroups.get(chatId);
    }

    public void setUserGroup(Long chatId, String groupNumber) {
        userGroups.put(chatId, groupNumber);
    }

    public void resetUserState(Long chatId) {
        userStates.remove(chatId);
        userGroups.remove(chatId);
    }
}

