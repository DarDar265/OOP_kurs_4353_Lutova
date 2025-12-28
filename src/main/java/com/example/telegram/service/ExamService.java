package com.example.telegram.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestTemplate;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;

@Service
public class ExamService {

    private static final Logger logger = LoggerFactory.getLogger(ExamService.class);
    private static final String API_BASE_URL = "https://digital.etu.ru/api/mobile";
    private final RestTemplate restTemplate;
    private final ObjectMapper objectMapper;

    public ExamService() {
        this.restTemplate = new RestTemplate();
        this.objectMapper = new ObjectMapper();
    }

    public String getNearExam(String groupNumber) {
        try {
            String examsJson = getExamsFromAPI(groupNumber);
            if (examsJson == null) {
                return "❌ Не удалось получить расписание экзаменов для группы " + groupNumber;
            }

            JsonNode exams = objectMapper.readTree(examsJson);
            
            // Извлекаем данные из структуры API (данные по ключу с номером группы)
            List<JsonNode> examList = extractExamsFromResponse(exams, groupNumber);
            
            LocalDateTime now = LocalDateTime.now();
            LocalDateTime nearestExam = null;
            String nearestExamInfo = null;

            logger.info("Обработка {} экзаменов для поиска ближайшего", examList.size());
            for (JsonNode exam : examList) {
                String dateStr = exam.path("date").asText("");
                String timeStr = exam.path("start_time").asText("");
                
                if (!dateStr.isEmpty() && !timeStr.isEmpty()) {
                    try {
                        // Формат даты: "15-01-2026"
                        String[] dateParts = dateStr.split("-");
                        if (dateParts.length == 3) {
                            int day = Integer.parseInt(dateParts[0]);
                            int month = Integer.parseInt(dateParts[1]);
                            int year = Integer.parseInt(dateParts[2]);
                            LocalDate date = LocalDate.of(year, month, day);
                            
                            String[] timeParts = timeStr.split(":");
                            LocalDateTime examDateTime = date.atTime(
                                Integer.parseInt(timeParts[0]),
                                Integer.parseInt(timeParts[1])
                            );

                            if (examDateTime.isAfter(now) && 
                                (nearestExam == null || examDateTime.isBefore(nearestExam))) {
                                nearestExam = examDateTime;
                                nearestExamInfo = formatExam(exam);
                            }
                        }
                    } catch (Exception e) {
                        logger.warn("Ошибка парсинга времени экзамена: {}", e.getMessage());
                    }
                }
            }

            if (nearestExamInfo != null) {
                return "📚 Ближайший экзамен для группы " + groupNumber + ":\n\n" + nearestExamInfo;
            } else {
                return "❌ Ближайших экзаменов не найдено для группы " + groupNumber;
            }
        } catch (Exception e) {
            logger.error("Ошибка при получении ближайшего экзамена: {}", e.getMessage());
            return "❌ Произошла ошибка при получении расписания экзаменов. Попробуйте позже.";
        }
    }

    public String getAllExams(String groupNumber) {
        try {
            String examsJson = getExamsFromAPI(groupNumber);
            if (examsJson == null) {
                return "❌ Не удалось получить расписание экзаменов для группы " + groupNumber;
            }

            JsonNode exams = objectMapper.readTree(examsJson);
            
            // Извлекаем данные из структуры API
            List<JsonNode> examNodes = extractExamsFromResponse(exams, groupNumber);
            
            List<String> examList = new ArrayList<>();

            logger.info("Обработка {} экзаменов", examNodes.size());
            for (JsonNode exam : examNodes) {
                examList.add(formatExam(exam));
            }

            if (examList.isEmpty()) {
                return "❌ Экзаменов не найдено для группы " + groupNumber;
            }

            StringBuilder result = new StringBuilder();
            result.append("📅 Расписание экзаменов для группы ").append(groupNumber).append(":\n\n");

            for (int i = 0; i < examList.size(); i++) {
                result.append(i + 1).append(". ").append(examList.get(i)).append("\n\n");
            }

            return result.toString();
        } catch (Exception e) {
            logger.error("Ошибка при получении всех экзаменов: {}", e.getMessage());
            return "❌ Произошла ошибка при получении расписания экзаменов. Попробуйте позже.";
        }
    }

    private String getExamsFromAPI(String groupNumber) {
        try {
            String[] urlVariants = {
                API_BASE_URL + "/exam?group=" + groupNumber,
                API_BASE_URL + "/exam?groupNumber=" + groupNumber,
                API_BASE_URL + "/exam?group=" + groupNumber + "&semester=current",
                "https://digital.etu.ru/api/mobile/exam?group=" + groupNumber,
                "https://digitalspb.etu.ru/api/mobile/exam?group=" + groupNumber
            };

            for (String url : urlVariants) {
                try {
                    logger.info("Попытка запроса к API экзаменов: {}", url);
                    String response = restTemplate.getForObject(url, String.class);
                    logger.info("Ответ API экзаменов (первые 500 символов): {}", 
                        response != null && response.length() > 500 ? 
                        response.substring(0, 500) + "..." : response);
                    
                    if (response != null && !response.isEmpty() && !response.equals("[]")) {
                        JsonNode jsonResponse = objectMapper.readTree(response);
                        if (jsonResponse.isArray() && jsonResponse.size() > 0) {
                            logger.info("Успешно получены данные экзаменов из API, количество: {}", jsonResponse.size());
                            return response;
                        } else if (jsonResponse.isObject()) {
                            // Проверяем структуру: данные по ключу с номером группы
                            if (jsonResponse.has(groupNumber)) {
                                logger.info("Найдены данные экзаменов для группы {} в структуре API", groupNumber);
                                return response;
                            } else if (jsonResponse.has("data") && jsonResponse.get("data").isArray()) {
                                logger.info("Найдены данные экзаменов в поле 'data'");
                                return response;
                            } else if (jsonResponse.has("exams") && jsonResponse.get("exams").isArray()) {
                                logger.info("Найдены данные экзаменов в поле 'exams'");
                                return response;
                            }
                        }
                        logger.warn("API экзаменов вернул пустой массив или неожиданную структуру");
                    } else {
                        logger.warn("API экзаменов вернул пустой ответ или null");
                    }
                } catch (Exception e) {
                    logger.error("Ошибка при запросе к {}: {}", url, e.getMessage(), e);
                }
            }

            logger.warn("API экзаменов недоступен, используем мок-данные");
            return getMockExams(groupNumber);
        } catch (Exception e) {
            logger.error("Критическая ошибка при запросе к API экзаменов: {}", e.getMessage());
            return getMockExams(groupNumber);
        }
    }

    private String getMockExams(String groupNumber) {
        logger.info("Используются мок-данные экзаменов для группы {}", groupNumber);
        return "[]";
    }

    private List<JsonNode> extractExamsFromResponse(JsonNode exams, String groupNumber) {
        List<JsonNode> examList = new ArrayList<>();
        
        if (exams.isObject()) {
            // Проверяем, есть ли данные по ключу с номером группы
            if (exams.has(groupNumber) && exams.get(groupNumber).isArray()) {
                JsonNode groupExams = exams.get(groupNumber);
                for (JsonNode exam : groupExams) {
                    examList.add(exam);
                }
            } else if (exams.has("data") && exams.get("data").isArray()) {
                for (JsonNode exam : exams.get("data")) {
                    examList.add(exam);
                }
            } else if (exams.has("exams") && exams.get("exams").isArray()) {
                for (JsonNode exam : exams.get("exams")) {
                    examList.add(exam);
                }
            }
        } else if (exams.isArray()) {
            for (JsonNode exam : exams) {
                examList.add(exam);
            }
        }
        
        return examList;
    }

    private String formatExam(JsonNode exam) {
        StringBuilder sb = new StringBuilder();
        
        // Реальные поля из API ЛЭТИ
        String date = exam.path("date").asText("Дата не указана");
        String time = exam.path("start_time").asText("Время не указано");
        String subject = exam.path("name").asText("Предмет не указан");
        String teacher = exam.path("teacher").asText("Преподаватель не указан");
        String room = exam.path("room").asText("Аудитория не указана");
        
        sb.append("📅 ").append(date);
        if (!time.equals("Время не указано")) {
            sb.append(" ").append(time);
        }
        sb.append("\n");
        sb.append("📖 ").append(subject).append("\n");
        sb.append("👤 ").append(teacher).append("\n");
        sb.append("🏢 ").append(room).append("\n");
        
        return sb.toString();
    }

    private String getFieldValue(JsonNode node, String... fieldNames) {
        String defaultValue = fieldNames[fieldNames.length - 1];
        
        for (int i = 0; i < fieldNames.length - 1; i++) {
            JsonNode field = node.path(fieldNames[i]);
            if (!field.isMissingNode() && !field.asText().isEmpty()) {
                return field.asText();
            }
        }
        
        return defaultValue;
    }
}

