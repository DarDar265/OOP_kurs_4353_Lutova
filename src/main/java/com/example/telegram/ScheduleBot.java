package com.example.telegram;

import com.example.telegram.model.UserState;
import com.example.telegram.service.ExamService;
import com.example.telegram.service.ScheduleService;
import com.example.telegram.service.UserStateService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.telegram.telegrambots.bots.TelegramLongPollingBot;
import org.telegram.telegrambots.meta.TelegramBotsApi;
import org.telegram.telegrambots.meta.api.methods.AnswerCallbackQuery;
import org.telegram.telegrambots.meta.api.methods.send.SendMessage;
import org.telegram.telegrambots.meta.api.objects.Update;
import org.telegram.telegrambots.meta.api.objects.replykeyboard.InlineKeyboardMarkup;
import org.telegram.telegrambots.meta.api.objects.replykeyboard.buttons.InlineKeyboardButton;
import org.telegram.telegrambots.meta.exceptions.TelegramApiException;
import org.telegram.telegrambots.updatesreceivers.DefaultBotSession;
import jakarta.annotation.PostConstruct;

import java.util.ArrayList;
import java.util.List;

@Service
public class ScheduleBot extends TelegramLongPollingBot {

    private static final Logger logger = LoggerFactory.getLogger(ScheduleBot.class);

    @Value("${telegram.botName}")
    private String botUsername;

    @Value("${telegram.token}")
    private String botToken;

    @Autowired
    private ScheduleService scheduleService;

    @Autowired
    private ExamService examService;

    @Autowired
    private UserStateService userStateService;

    @PostConstruct
    public void init() {
        logger.info("=".repeat(50));
        logger.info("🤖 BOT INITIALIZATION");
        logger.info("🤖 Username: @{}", botUsername);
        logger.info("🤖 Token format OK: {}-character token", botToken.length());

        try {
            TelegramBotsApi botsApi = new TelegramBotsApi(DefaultBotSession.class);
            botsApi.registerBot(this);
            logger.info("✅ Bot successfully registered with Telegram!");
            logger.info("✅ Now listening for messages...");
        } catch (TelegramApiException e) {
            logger.error("❌ Failed to register bot: {}", e.getMessage());
            if (e.getMessage().contains("Conflict")) {
                logger.error("❌ Another instance of bot is already running!");
            }
        }
        logger.info("=".repeat(50));
    }

    @Override
    public String getBotUsername() {
        return botUsername;
    }

    @Override
    public String getBotToken() {
        return botToken;
    }

    @Override
    public void onUpdateReceived(Update update) {
        logger.info("=".repeat(30));
        logger.info("📩 UPDATE RECEIVED!");

        // Обработка нажатия на кнопки)
        if (update.hasCallbackQuery()) {
            handleCallbackQuery(update);
            return;
        }

        // Обработка обычных сообщений
        if (update.hasMessage() && update.getMessage().hasText()) {
            Long chatId = update.getMessage().getChatId();
            String text = update.getMessage().getText();
            String userName = update.getMessage().getFrom().getUserName();

            logger.info("👤 From: @{} (ID: {})", userName, chatId);
            logger.info("💬 Text: {}", text);

            handleMessage(chatId, text);
        }
        logger.info("=".repeat(30));
    }

    private void handleMessage(Long chatId, String text) {
        UserState state = userStateService.getUserState(chatId);
        String groupNumber = userStateService.getUserGroup(chatId);

        // Команда /start всегда возвращает в главное меню
        if (text.equals("/start")) {
            userStateService.setUserState(chatId, UserState.MAIN_MENU);
            sendMainMenu(chatId);
            return;
        }

        // Обработка в зависимости от состояния
        switch (state) {
            case WAITING_GROUP_SCHEDULE:
                if (isValidGroupNumber(text)) {
                    userStateService.setUserGroup(chatId, text);
                    userStateService.setUserState(chatId, UserState.SCHEDULE_MENU);
                    sendScheduleMenu(chatId, text);
                } else {
                    sendMessage(chatId, "❌ Пожалуйста, введите корректный номер группы (например: 4353)");
                }
                break;

            case WAITING_GROUP_EXAM:
                if (isValidGroupNumber(text)) {
                    userStateService.setUserGroup(chatId, text);
                    userStateService.setUserState(chatId, UserState.EXAM_MENU);
                    sendExamMenu(chatId, text);
                } else {
                    sendMessage(chatId, "❌ Пожалуйста, введите корректный номер группы (например: 4353)");
                }
                break;

            default:
                // Если команда не распознана, показываем главное меню
                sendMainMenu(chatId);
                break;
        }
    }

    private void handleCallbackQuery(Update update) {
        String callbackData = update.getCallbackQuery().getData();
        Long chatId = update.getCallbackQuery().getMessage().getChatId();
        String userName = update.getCallbackQuery().getFrom().getUserName();

        logger.info("🔘 Callback from: @{} (ID: {})", userName, chatId);
        logger.info("🔘 Callback data: {}", callbackData);

        // Подтверждаем получение callback
        try {
            AnswerCallbackQuery answer = new AnswerCallbackQuery();
            answer.setCallbackQueryId(update.getCallbackQuery().getId());
            execute(answer);
        } catch (TelegramApiException e) {
            logger.error("❌ Failed to answer callback query: {}", e.getMessage());
        }

        String groupNumber = userStateService.getUserGroup(chatId);

        if (callbackData.startsWith("main_")) {
            handleMainMenuCallback(chatId, callbackData);
        } else if (callbackData.startsWith("schedule_")) {
            handleScheduleCallback(chatId, callbackData, groupNumber);
        } else if (callbackData.startsWith("exam_")) {
            handleExamCallback(chatId, callbackData, groupNumber);
        } else if (callbackData.startsWith("day_")) {
            handleDayCallback(chatId, callbackData, groupNumber);
        }
    }

    private void handleMainMenuCallback(Long chatId, String callbackData) {
        switch (callbackData) {
            case "main_schedule":
                userStateService.setUserState(chatId, UserState.WAITING_GROUP_SCHEDULE);
                sendMessage(chatId, "📝 Пожалуйста, введите номер группы:");
                break;
            case "main_exam":
                userStateService.setUserState(chatId, UserState.WAITING_GROUP_EXAM);
                sendMessage(chatId, "📝 Пожалуйста, введите номер группы:");
                break;
            case "main_help":
                sendHelpMessage(chatId);
                break;
            case "main_back":
                sendMainMenu(chatId);
                break;
        }
    }

    private void handleScheduleCallback(Long chatId, String callbackData, String groupNumber) {
        if (groupNumber == null) {
            sendMessage(chatId, "❌ Номер группы не указан. Пожалуйста, начните заново с /start");
            return;
        }

        switch (callbackData) {
            case "schedule_near":
                String nearLesson = scheduleService.getNearLesson(groupNumber);
                sendMessage(chatId, nearLesson);
                sendScheduleMenu(chatId, groupNumber);
                break;
            case "schedule_tomorrow":
                String tomorrow = scheduleService.getTomorrowSchedule(groupNumber);
                sendMessage(chatId, tomorrow);
                sendScheduleMenu(chatId, groupNumber);
                break;
            case "schedule_week_odd":
                String weekOdd = scheduleService.getWeekSchedule("нечетная", groupNumber);
                sendMessage(chatId, weekOdd);
                sendScheduleMenu(chatId, groupNumber);
                break;
            case "schedule_week_even":
                String weekEven = scheduleService.getWeekSchedule("четная", groupNumber);
                sendMessage(chatId, weekEven);
                sendScheduleMenu(chatId, groupNumber);
                break;
            case "schedule_day":
                sendDaySelectionMenu(chatId, groupNumber);
                break;
            case "schedule_menu":
                sendScheduleMenu(chatId, groupNumber);
                break;
            case "schedule_back":
                sendMainMenu(chatId);
                break;
        }
    }

    private void handleDayCallback(Long chatId, String callbackData, String groupNumber) {
        if (groupNumber == null) {
            sendMessage(chatId, "❌ Номер группы не указан. Пожалуйста, начните заново с /start");
            return;
        }

        // Формат: day_<day>_<week>
        // Например: day_monday_odd или day_monday_even
        String[] parts = callbackData.split("_");
        if (parts.length >= 3) {
            String day = parts[1];
            String week = parts[2];

            String dayRussian = getDayRussian(day);
            String weekRussian = week.equals("odd") ? "нечетная" : "четная";

            String schedule = scheduleService.getDaySchedule(dayRussian, weekRussian, groupNumber);
            sendMessage(chatId, schedule);
            sendScheduleMenu(chatId, groupNumber);
        }
    }

    private void handleExamCallback(Long chatId, String callbackData, String groupNumber) {
        if (groupNumber == null) {
            sendMessage(chatId, "❌ Номер группы не указан. Пожалуйста, начните заново с /start");
            return;
        }

        switch (callbackData) {
            case "exam_near":
                String nearExam = examService.getNearExam(groupNumber);
                sendMessage(chatId, nearExam);
                sendExamMenu(chatId, groupNumber);
                break;
            case "exam_all":
                String allExams = examService.getAllExams(groupNumber);
                sendMessage(chatId, allExams);
                sendExamMenu(chatId, groupNumber);
                break;
            case "exam_back":
                sendMainMenu(chatId);
                break;
        }
    }

    private void sendMainMenu(Long chatId) {
        String text = "👋 Добро пожаловать в бот расписания ЛЭТИ!\n\n" +
                     "Выберите раздел:";

        InlineKeyboardMarkup keyboard = new InlineKeyboardMarkup();
        List<List<InlineKeyboardButton>> rows = new ArrayList<>();

        // Первая строка
        List<InlineKeyboardButton> row1 = new ArrayList<>();
        InlineKeyboardButton btnSchedule = new InlineKeyboardButton();
        btnSchedule.setText("📅 Расписание");
        btnSchedule.setCallbackData("main_schedule");
        row1.add(btnSchedule);

        InlineKeyboardButton btnExam = new InlineKeyboardButton();
        btnExam.setText("📚 Экзамены");
        btnExam.setCallbackData("main_exam");
        row1.add(btnExam);
        rows.add(row1);

        // Вторая строка
        List<InlineKeyboardButton> row2 = new ArrayList<>();
        InlineKeyboardButton btnHelp = new InlineKeyboardButton();
        btnHelp.setText("ℹ️ Инструкция");
        btnHelp.setCallbackData("main_help");
        row2.add(btnHelp);
        rows.add(row2);

        keyboard.setKeyboard(rows);
        sendMessage(chatId, text, keyboard);
    }

    private void sendScheduleMenu(Long chatId, String groupNumber) {
        String text = "📅 Расписание для группы " + groupNumber + "\n\n" +
                     "Выберите действие:";

        InlineKeyboardMarkup keyboard = new InlineKeyboardMarkup();
        List<List<InlineKeyboardButton>> rows = new ArrayList<>();

        // Ближайшее занятие
        List<InlineKeyboardButton> row1 = new ArrayList<>();
        InlineKeyboardButton btnNear = new InlineKeyboardButton();
        btnNear.setText("⏰ Ближайшее занятие");
        btnNear.setCallbackData("schedule_near");
        row1.add(btnNear);
        rows.add(row1);

        // Расписание на день
        List<InlineKeyboardButton> row2 = new ArrayList<>();
        InlineKeyboardButton btnDay = new InlineKeyboardButton();
        btnDay.setText("📆 Расписание в указанный день");
        btnDay.setCallbackData("schedule_day");
        row2.add(btnDay);
        rows.add(row2);

        // Расписание на завтра
        List<InlineKeyboardButton> row3 = new ArrayList<>();
        InlineKeyboardButton btnTomorrow = new InlineKeyboardButton();
        btnTomorrow.setText("📅 Расписание на следующий день");
        btnTomorrow.setCallbackData("schedule_tomorrow");
        row3.add(btnTomorrow);
        rows.add(row3);

        // Расписание на неделю
        List<InlineKeyboardButton> row4 = new ArrayList<>();
        InlineKeyboardButton btnWeekOdd = new InlineKeyboardButton();
        btnWeekOdd.setText("📊 Неделя (нечетная)");
        btnWeekOdd.setCallbackData("schedule_week_odd");
        row4.add(btnWeekOdd);

        InlineKeyboardButton btnWeekEven = new InlineKeyboardButton();
        btnWeekEven.setText("📊 Неделя (четная)");
        btnWeekEven.setCallbackData("schedule_week_even");
        row4.add(btnWeekEven);
        rows.add(row4);

        // Назад
        List<InlineKeyboardButton> row5 = new ArrayList<>();
        InlineKeyboardButton btnBack = new InlineKeyboardButton();
        btnBack.setText("◀️ Назад");
        btnBack.setCallbackData("schedule_back");
        row5.add(btnBack);
        rows.add(row5);

        keyboard.setKeyboard(rows);
        sendMessage(chatId, text, keyboard);
    }

    private void sendDaySelectionMenu(Long chatId, String groupNumber) {
        String text = "📆 Выберите день недели для группы " + groupNumber + ":\n\n" +
                     "Для каждого дня выберите четную или нечетную неделю:";

        InlineKeyboardMarkup keyboard = new InlineKeyboardMarkup();
        List<List<InlineKeyboardButton>> rows = new ArrayList<>();

        String[] days = {"monday", "tuesday", "wednesday", "thursday", "friday", "saturday"};
        String[] dayNames = {"Понедельник", "Вторник", "Среда", "Четверг", "Пятница", "Суббота"};

        // Создаем кнопки для каждого дня (нечетная и четная неделя в одной строке)
        for (int i = 0; i < days.length; i++) {
            List<InlineKeyboardButton> row = new ArrayList<>();

            // Нечетная неделя
            InlineKeyboardButton btnOdd = new InlineKeyboardButton();
            btnOdd.setText(dayNames[i] + " (нечет.)");
            btnOdd.setCallbackData("day_" + days[i] + "_odd");
            row.add(btnOdd);

            // Четная неделя
            InlineKeyboardButton btnEven = new InlineKeyboardButton();
            btnEven.setText(dayNames[i] + " (чет.)");
            btnEven.setCallbackData("day_" + days[i] + "_even");
            row.add(btnEven);

            rows.add(row);
        }

        // Кнопка назад
        List<InlineKeyboardButton> backRow = new ArrayList<>();
        InlineKeyboardButton btnBack = new InlineKeyboardButton();
        btnBack.setText("◀️ Назад к расписанию");
        btnBack.setCallbackData("schedule_menu");
        backRow.add(btnBack);
        rows.add(backRow);

        keyboard.setKeyboard(rows);
        sendMessage(chatId, text, keyboard);
    }

    private void sendExamMenu(Long chatId, String groupNumber) {
        String text = "📚 Экзамены для группы " + groupNumber + "\n\n" +
                     "Выберите действие:";

        InlineKeyboardMarkup keyboard = new InlineKeyboardMarkup();
        List<List<InlineKeyboardButton>> rows = new ArrayList<>();

        // Ближайший экзамен
        List<InlineKeyboardButton> row1 = new ArrayList<>();
        InlineKeyboardButton btnNear = new InlineKeyboardButton();
        btnNear.setText("⏰ Ближайший экзамен");
        btnNear.setCallbackData("exam_near");
        row1.add(btnNear);
        rows.add(row1);

        // Все экзамены
        List<InlineKeyboardButton> row2 = new ArrayList<>();
        InlineKeyboardButton btnAll = new InlineKeyboardButton();
        btnAll.setText("📋 Список всех экзаменов");
        btnAll.setCallbackData("exam_all");
        row2.add(btnAll);
        rows.add(row2);

        // Назад
        List<InlineKeyboardButton> row3 = new ArrayList<>();
        InlineKeyboardButton btnBack = new InlineKeyboardButton();
        btnBack.setText("◀️ Назад");
        btnBack.setCallbackData("exam_back");
        row3.add(btnBack);
        rows.add(row3);

        keyboard.setKeyboard(rows);
        sendMessage(chatId, text, keyboard);
    }

    private void sendHelpMessage(Long chatId) {
        String text = "ℹ️ Инструкция по использованию бота\n\n" +
                     "📚 Доступные команды:\n" +
                     "• /start - вернуться в главное меню\n\n" +
                     "📅 Расписание:\n" +
                     "• Ближайшее занятие - показывает ближайшее занятие для вашей группы\n" +
                     "• Расписание в указанный день - выбор дня недели (понедельник-суббота)\n" +
                     "• Расписание на следующий день - автоматически определяет завтрашний день\n" +
                     "• Расписание на всю неделю - выбор четной или нечетной недели\n\n" +
                     "📚 Экзамены:\n" +
                     "• Ближайший экзамен - показывает ближайший экзамен\n" +
                     "• Список всех экзаменов - полное расписание экзаменов\n\n" +
                     "💡 Используйте кнопки для навигации по меню!";

        InlineKeyboardMarkup keyboard = new InlineKeyboardMarkup();
        List<List<InlineKeyboardButton>> rows = new ArrayList<>();
        List<InlineKeyboardButton> row = new ArrayList<>();
        InlineKeyboardButton btnBack = new InlineKeyboardButton();
        btnBack.setText("◀️ Назад");
        btnBack.setCallbackData("main_back");
        row.add(btnBack);
        rows.add(row);
        keyboard.setKeyboard(rows);
        sendMessage(chatId, text, keyboard);
    }

    private void sendMessage(Long chatId, String text, InlineKeyboardMarkup keyboard) {
        try {
            SendMessage message = SendMessage.builder()
                    .chatId(chatId.toString())
                    .text(text)
                    .replyMarkup(keyboard)
                    .build();

            execute(message);
            logger.info("✅ Response sent to {}", chatId);
        } catch (TelegramApiException e) {
            logger.error("❌ Send failed: {}", e.getMessage());
        }
    }

    private void sendMessage(Long chatId, String text) {
        try {
            SendMessage message = SendMessage.builder()
                    .chatId(chatId.toString())
                    .text(text)
                    .build();

            execute(message);
            logger.info("✅ Response sent to {}", chatId);
        } catch (TelegramApiException e) {
            logger.error("❌ Send failed: {}", e.getMessage());
        }
    }

    private boolean isValidGroupNumber(String text) {
        return text != null && text.matches("\\d+") && text.length() >= 3 && text.length() <= 10;
    }

    private String getDayRussian(String day) {
        switch (day.toLowerCase()) {
            case "monday": return "понедельник";
            case "tuesday": return "вторник";
            case "wednesday": return "среда";
            case "thursday": return "четверг";
            case "friday": return "пятница";
            case "saturday": return "суббота";
            case "sunday": return "воскресенье";
            default: return "понедельник";
        }
    }
}
