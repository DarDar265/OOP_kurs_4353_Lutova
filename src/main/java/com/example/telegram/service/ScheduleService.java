package com.example.telegram.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestTemplate;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.*;

@Service
public class ScheduleService {

    private static final Logger logger = LoggerFactory.getLogger(ScheduleService.class);
    private static final String API_BASE_URL = "https://digital.etu.ru/api/mobile";
    private final RestTemplate restTemplate;
    private final ObjectMapper objectMapper;

    public ScheduleService() {
        this.restTemplate = new RestTemplate();
        this.objectMapper = new ObjectMapper();
    }

    public String getNearLesson(String groupNumber) {
        try {
            // Получаем текущее расписание
            String scheduleJson = getScheduleFromAPI(groupNumber);
            if (scheduleJson == null) {
                return "❌ Не удалось получить расписание для группы " + groupNumber;
            }

            JsonNode schedule = objectMapper.readTree(scheduleJson);
            
            // Извлекаем занятия, сгруппированные по дням недели
            Map<Integer, List<JsonNode>> lessonsByDay = extractLessonsByDayFromSchedule(schedule, groupNumber);
            
            LocalDateTime now = LocalDateTime.now();
            LocalDate today = LocalDate.now();
            DayOfWeek currentDay = today.getDayOfWeek();
            LocalDateTime nearestLesson = null;
            String nearestLessonInfo = null;

            // Проходим по всем дням недели, начиная с сегодняшнего
            logger.info("Поиск ближайшего занятия, текущий день: {}", currentDay);
            
            for (int dayOffset = 0; dayOffset < 14; dayOffset++) { // Проверяем на 2 недели вперед
                LocalDate targetDate = today.plusDays(dayOffset);
                DayOfWeek targetDay = targetDate.getDayOfWeek();
                int dayIndex = targetDay.getValue() - 1; // 0=понедельник, 6=воскресенье
                
                List<JsonNode> dayLessons = lessonsByDay.getOrDefault(dayIndex, new ArrayList<>());
                
                for (JsonNode lesson : dayLessons) {
                    String week = lesson.path("week").asText("1");
                    String timeStr = lesson.path("start_time").asText("");
                    
                    if (!timeStr.isEmpty()) {
                        try {
                            // Определяем четность недели для целевой даты
                            int weekOfYear = targetDate.get(java.time.temporal.WeekFields.ISO.weekOfWeekBasedYear());
                            boolean targetWeekIsEven = (weekOfYear % 2 == 0);
                            boolean lessonWeekIsEven = week.equals("2");
                            
                            // Проверяем соответствие недели
                            if (lessonWeekIsEven == targetWeekIsEven) {
                                String[] timeParts = timeStr.split("-")[0].trim().split(":");
                                LocalDateTime lessonDateTime = targetDate.atTime(
                                    Integer.parseInt(timeParts[0]),
                                    Integer.parseInt(timeParts[1])
                                );

                                // Если занятие в будущем и ближе, чем текущее ближайшее
                                if (lessonDateTime.isAfter(now) && 
                                    (nearestLesson == null || lessonDateTime.isBefore(nearestLesson))) {
                                    nearestLesson = lessonDateTime;
                                    nearestLessonInfo = formatLesson(lesson);
                                    logger.info("Найдено ближайшее занятие: {} в {}", 
                                        lesson.path("name").asText(), lessonDateTime);
                                }
                            }
                        } catch (Exception e) {
                            logger.warn("Ошибка парсинга времени занятия: {}", e.getMessage());
                        }
                    }
                }
                
                // Если нашли ближайшее занятие, можно прекратить поиск
                if (nearestLesson != null && dayOffset > 0) {
                    break;
                }
            }

            if (nearestLessonInfo != null) {
                return "📚 Ближайшее занятие для группы " + groupNumber + ":\n\n" + nearestLessonInfo;
            } else {
                return "❌ Ближайших занятий не найдено для группы " + groupNumber;
            }
        } catch (Exception e) {
            logger.error("Ошибка при получении ближайшего занятия: {}", e.getMessage());
            return "❌ Произошла ошибка при получении расписания. Попробуйте позже.";
        }
    }

    public String getDaySchedule(String day, String weekNumber, String groupNumber) {
        try {
            String scheduleJson = getScheduleFromAPI(groupNumber);
            if (scheduleJson == null) {
                return "❌ Не удалось получить расписание для группы " + groupNumber;
            }

            JsonNode schedule = objectMapper.readTree(scheduleJson);
            
            List<String> lessons = new ArrayList<>();
            DayOfWeek targetDay = parseDayOfWeek(day);
            boolean isEvenWeek = weekNumber.equalsIgnoreCase("четная") || 
                                weekNumber.equalsIgnoreCase("even") || 
                                weekNumber.equals("2");

            logger.info("Обработка занятий для дня {}", day);
            
            // Извлекаем занятия по дням
            Map<Integer, List<JsonNode>> lessonsByDay = extractLessonsByDayFromSchedule(schedule, groupNumber);
            
            // Получаем индекс дня недели (0=понедельник, 6=воскресенье)
            int targetDayIndex = targetDay.getValue() - 1; // DayOfWeek: 1=Monday, 7=Sunday
            
            List<JsonNode> dayLessons = lessonsByDay.getOrDefault(targetDayIndex, new ArrayList<>());
            
            for (JsonNode lesson : dayLessons) {
                String week = lesson.path("week").asText("1");
                boolean lessonIsEven = week.equals("2");
                
                // Проверяем соответствие недели
                if (lessonIsEven == isEvenWeek) {
                    lessons.add(formatLesson(lesson));
                }
            }

            if (lessons.isEmpty()) {
                return "❌ Занятий не найдено для группы " + groupNumber + 
                       " в " + day + " (" + weekNumber + " неделя)";
            }

            StringBuilder result = new StringBuilder();
            result.append("📅 Расписание для группы ").append(groupNumber)
                  .append("\n📆 День: ").append(day)
                  .append("\n📊 Неделя: ").append(weekNumber)
                  .append("\n\n");

            for (int i = 0; i < lessons.size(); i++) {
                result.append(i + 1).append(". ").append(lessons.get(i)).append("\n\n");
            }

            return result.toString();
        } catch (Exception e) {
            logger.error("Ошибка при получении расписания на день: {}", e.getMessage());
            return "❌ Произошла ошибка при получении расписания. Попробуйте позже.";
        }
    }

    public String getTomorrowSchedule(String groupNumber) {
        try {
            LocalDate tomorrow = LocalDate.now().plusDays(1);
            DayOfWeek tomorrowDay = tomorrow.getDayOfWeek();
            
            // Определяем четность недели
            int weekOfYear = tomorrow.get(java.time.temporal.WeekFields.ISO.weekOfWeekBasedYear());
            boolean isEvenWeek = (weekOfYear % 2 == 0);
            String weekNumber = isEvenWeek ? "четная" : "нечетная";

            String dayName = getDayNameInRussian(tomorrowDay);
            
            return getDaySchedule(dayName, weekNumber, groupNumber);
        } catch (Exception e) {
            logger.error("Ошибка при получении расписания на завтра: {}", e.getMessage());
            return "❌ Произошла ошибка при получении расписания на завтра.";
        }
    }

    public String getWeekSchedule(String weekNumber, String groupNumber) {
        try {
            String scheduleJson = getScheduleFromAPI(groupNumber);
            if (scheduleJson == null) {
                return "❌ Не удалось получить расписание для группы " + groupNumber;
            }

            JsonNode schedule = objectMapper.readTree(scheduleJson);
            
            // Извлекаем данные из структуры API
            Map<Integer, List<JsonNode>> lessonsByDay = extractLessonsByDayFromSchedule(schedule, groupNumber);
            
            boolean isEvenWeek = weekNumber.equalsIgnoreCase("четная") || 
                                weekNumber.equalsIgnoreCase("even") || 
                                weekNumber.equals("2");

            Map<DayOfWeek, List<String>> weekLessons = new LinkedHashMap<>();
            for (DayOfWeek day : DayOfWeek.values()) {
                weekLessons.put(day, new ArrayList<>());
            }

            logger.info("Обработка занятий для недели {}", weekNumber);
            
            // Проходим по дням (0=понедельник, 6=воскресенье)
            for (int dayIndex = 0; dayIndex < 7; dayIndex++) {
                List<JsonNode> dayLessons = lessonsByDay.getOrDefault(dayIndex, new ArrayList<>());
                DayOfWeek dayOfWeek = DayOfWeek.of((dayIndex % 7) + 1); // Преобразуем индекс в DayOfWeek
                
                for (JsonNode lesson : dayLessons) {
                    String week = lesson.path("week").asText("1");
                    boolean lessonIsEven = week.equals("2");
                    
                    if (lessonIsEven == isEvenWeek) {
                        weekLessons.get(dayOfWeek).add(formatLesson(lesson));
                    }
                }
            }

            StringBuilder result = new StringBuilder();
            result.append("📅 Расписание на неделю для группы ").append(groupNumber)
                  .append("\n📊 Неделя: ").append(weekNumber)
                  .append("\n\n");

            String[] dayNames = {"Понедельник", "Вторник", "Среда", "Четверг", "Пятница", "Суббота", "Воскресенье"};
            DayOfWeek[] days = DayOfWeek.values();

            for (int i = 0; i < days.length; i++) {
                List<String> lessons = weekLessons.get(days[i]);
                result.append("📆 ").append(dayNames[i]).append(":\n");
                
                if (lessons.isEmpty()) {
                    result.append("   Нет занятий\n\n");
                } else {
                    for (int j = 0; j < lessons.size(); j++) {
                        result.append("   ").append(j + 1).append(". ").append(lessons.get(j)).append("\n");
                    }
                    result.append("\n");
                }
            }

            return result.toString();
        } catch (Exception e) {
            logger.error("Ошибка при получении расписания на неделю: {}", e.getMessage());
            return "❌ Произошла ошибка при получении расписания. Попробуйте позже.";
        }
    }

    private List<JsonNode> extractLessonsFromSchedule(JsonNode schedule, String groupNumber) {
        List<JsonNode> allLessons = new ArrayList<>();
        
        if (schedule.isObject()) {
            // Проверяем, есть ли данные по ключу с номером группы
            if (schedule.has(groupNumber)) {
                JsonNode groupData = schedule.get(groupNumber);
                if (groupData.has("days") && groupData.get("days").isObject()) {
                    JsonNode days = groupData.get("days");
                    // Проходим по всем дням (0-6)
                    for (int i = 0; i < 7; i++) {
                        String dayKey = String.valueOf(i);
                        if (days.has(dayKey) && days.get(dayKey).has("lessons")) {
                            JsonNode lessons = days.get(dayKey).get("lessons");
                            if (lessons.isArray()) {
                                for (JsonNode lesson : lessons) {
                                    allLessons.add(lesson);
                                }
                            }
                        }
                    }
                }
            } else if (schedule.has("data") && schedule.get("data").isArray()) {
                // Альтернативная структура
                for (JsonNode item : schedule.get("data")) {
                    allLessons.add(item);
                }
            }
        } else if (schedule.isArray()) {
            // Если это уже массив
            for (JsonNode lesson : schedule) {
                allLessons.add(lesson);
            }
        }
        
        return allLessons;
    }

    private Map<Integer, List<JsonNode>> extractLessonsByDayFromSchedule(JsonNode schedule, String groupNumber) {
        Map<Integer, List<JsonNode>> lessonsByDay = new HashMap<>();
        for (int i = 0; i < 7; i++) {
            lessonsByDay.put(i, new ArrayList<>());
        }
        
        if (schedule.isObject()) {
            // Проверяем, есть ли данные по ключу с номером группы
            if (schedule.has(groupNumber)) {
                JsonNode groupData = schedule.get(groupNumber);
                if (groupData.has("days") && groupData.get("days").isObject()) {
                    JsonNode days = groupData.get("days");
                    // Проходим по всем дням (0-6)
                    for (int i = 0; i < 7; i++) {
                        String dayKey = String.valueOf(i);
                        if (days.has(dayKey) && days.get(dayKey).has("lessons")) {
                            JsonNode lessons = days.get(dayKey).get("lessons");
                            if (lessons.isArray()) {
                                for (JsonNode lesson : lessons) {
                                    lessonsByDay.get(i).add(lesson);
                                }
                            }
                        }
                    }
                }
            }
        }
        
        return lessonsByDay;
    }

    private String getScheduleFromAPI(String groupNumber) {
        try {
            // Пробуем разные варианты URL API
            // API может требовать дополнительные параметры: дату, семестр и т.д.
            String[] urlVariants = {
                API_BASE_URL + "/schedule?group=" + groupNumber,
                API_BASE_URL + "/schedule?groupNumber=" + groupNumber,
                API_BASE_URL + "/schedule?group=" + groupNumber + "&semester=current",
                "https://digital.etu.ru/api/mobile/schedule?group=" + groupNumber,
                "https://digitalspb.etu.ru/api/mobile/schedule?group=" + groupNumber,
                "https://digital.etu.ru/api/mobile/schedule?group=" + groupNumber + "&semester=current"
            };

            for (String url : urlVariants) {
                try {
                    logger.info("Попытка запроса к API: {}", url);
                    String response = restTemplate.getForObject(url, String.class);
                    logger.info("Ответ API (первые 500 символов): {}", 
                        response != null && response.length() > 500 ? 
                        response.substring(0, 500) + "..." : response);
                    
                    if (response != null && !response.isEmpty() && !response.equals("[]")) {
                        // Проверяем, что это валидный JSON и не пустой массив
                        JsonNode jsonResponse = objectMapper.readTree(response);
                        if (jsonResponse.isArray() && jsonResponse.size() > 0) {
                            logger.info("Успешно получены данные из API, количество записей: {}", jsonResponse.size());
                            return response;
                        } else if (jsonResponse.isObject()) {
                            // Проверяем структуру: данные по ключу с номером группы
                            if (jsonResponse.has(groupNumber)) {
                                logger.info("Найдены данные для группы {} в структуре API", groupNumber);
                                return response;
                            } else if (jsonResponse.has("data") && jsonResponse.get("data").isArray()) {
                                logger.info("Найдены данные в поле 'data'");
                                return response;
                            } else if (jsonResponse.has("schedule") && jsonResponse.get("schedule").isArray()) {
                                logger.info("Найдены данные в поле 'schedule'");
                                return response;
                            }
                        }
                        logger.warn("API вернул пустой массив или неожиданную структуру");
                    } else {
                        logger.warn("API вернул пустой ответ или null");
                    }
                } catch (Exception e) {
                    logger.error("Ошибка при запросе к {}: {}", url, e.getMessage(), e);
                }
            }

            logger.warn("API недоступен, используем мок-данные");
            return getMockSchedule(groupNumber);
        } catch (Exception e) {
            logger.error("Критическая ошибка при запросе к API: {}", e.getMessage());
            return getMockSchedule(groupNumber);
        }
    }

    private String getMockSchedule(String groupNumber) {
        // Возвращаем примерные данные для демонстрации
        logger.info("Используются мок-данные для группы {}", groupNumber);
        return "[]";
    }

    private String formatLesson(JsonNode lesson) {
        StringBuilder sb = new StringBuilder();
        
        // Реальные поля из API ЛЭТИ
        String startTime = lesson.path("start_time").asText("");
        String endTime = lesson.path("end_time").asText("");
        String time = startTime;
        if (!endTime.isEmpty()) {
            time = startTime + " - " + endTime;
        }
        if (time.isEmpty()) {
            time = "Время не указано";
        }
        
        String subject = lesson.path("name").asText("Предмет не указан");
        String teacher = lesson.path("teacher").asText("Преподаватель не указан");
        String room = lesson.path("room").asText("Аудитория не указана");
        String subjectType = lesson.path("subjectType").asText("");
        
        sb.append("🕐 ").append(time).append("\n");
        if (!subjectType.isEmpty()) {
            sb.append("📚 Тип: ").append(subjectType).append("\n");
        }
        sb.append("📖 ").append(subject).append("\n");
        sb.append("👤 ").append(teacher).append("\n");
        sb.append("🏢 ").append(room).append("\n");
        
        return sb.toString();
    }

    private String getFieldValue(JsonNode node, String... fieldNames) {
        String defaultValue = fieldNames[fieldNames.length - 1]; // Последний элемент - значение по умолчанию
        
        for (int i = 0; i < fieldNames.length - 1; i++) {
            JsonNode field = node.path(fieldNames[i]);
            if (!field.isMissingNode() && !field.asText().isEmpty()) {
                return field.asText();
            }
        }
        
        return defaultValue;
    }

    private DayOfWeek parseDayOfWeek(String day) {
        String dayLower = day.toLowerCase();
        switch (dayLower) {
            case "понедельник": case "monday": case "mon": return DayOfWeek.MONDAY;
            case "вторник": case "tuesday": case "tue": return DayOfWeek.TUESDAY;
            case "среда": case "wednesday": case "wed": return DayOfWeek.WEDNESDAY;
            case "четверг": case "thursday": case "thu": return DayOfWeek.THURSDAY;
            case "пятница": case "friday": case "fri": return DayOfWeek.FRIDAY;
            case "суббота": case "saturday": case "sat": return DayOfWeek.SATURDAY;
            case "воскресенье": case "sunday": case "sun": return DayOfWeek.SUNDAY;
            default: return DayOfWeek.MONDAY;
        }
    }

    private String getDayNameInRussian(DayOfWeek day) {
        switch (day) {
            case MONDAY: return "понедельник";
            case TUESDAY: return "вторник";
            case WEDNESDAY: return "среда";
            case THURSDAY: return "четверг";
            case FRIDAY: return "пятница";
            case SATURDAY: return "суббота";
            case SUNDAY: return "воскресенье";
            default: return "понедельник";
        }
    }
}

