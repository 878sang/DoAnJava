package com.doan.service;

import com.doan.entity.CourseLesson;
import com.doan.entity.Document;
import com.doan.entity.SiteSetting;
import com.doan.entity.User;
import com.doan.repository.CourseLessonRepository;
import com.doan.repository.DocumentRepository;
import com.doan.repository.SiteSettingRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.Duration;
import java.util.Arrays;
import java.util.Base64;
import java.util.List;
import java.util.Map;

/**
 * Trợ lý AI học tập Google Gemini.
 * Hỗ trợ đọc trực tiếp video YouTube (file_data + video_metadata theo mốc thời gian),
 * ảnh chụp khung hình từ video HTML5 (inline_data) và video tải lên dung lượng nhỏ.
 * Thứ tự ưu tiên API Key:
 *   1. SiteSetting("gemini_api_key") trong Admin -> Cài đặt
 *   2. Biến môi trường GEMINI_API_KEY
 *   3. Thuộc tính gemini.api.key trong application.properties
 * Tự động fallback qua nhiều model nếu một model quá tải (503/429) hoặc không khả dụng (404).
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class GeminiAiService {

    private final SiteSettingRepository settingRepo;
    private final CourseLessonRepository lessonRepo;
    private final DocumentRepository docRepo;
    private final com.doan.repository.VideoInteractionRepository interactionRepo;

    @Value("${gemini.api.key:}")
    private String configuredApiKey;

    @Value("${gemini.models:gemini-flash-lite-latest,gemini-2.5-flash-lite,gemini-3-flash-preview,gemini-2.5-flash}")
    private String configuredModels;

    @Value("${app.upload.dir:uploads}")
    private String uploadDir;

    private final HttpClient httpClient = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(10))
            .build();

    public String ask(String userMessage, Long lessonId, Long documentId, User user) {
        return ask(userMessage, lessonId, documentId, null, null, null, null, user);
    }

    public String ask(String userMessage, Long lessonId, Long documentId, String documentTitleFallback, User user) {
        return ask(userMessage, lessonId, documentId, documentTitleFallback, null, null, null, user);
    }

    public String ask(String userMessage,
                      Long lessonId,
                      Long documentId,
                      String documentTitleFallback,
                      List<Map<String, String>> history,
                      User user) {
        return ask(userMessage, lessonId, documentId, documentTitleFallback, history, null, null, user);
    }

    public String ask(String userMessage,
                      Long lessonId,
                      Long documentId,
                      String documentTitleFallback,
                      List<Map<String, String>> history,
                      Integer videoTimestamp,
                      String frameBase64,
                      User user) {
        if (userMessage == null || userMessage.isBlank()) {
            return "Bạn hãy nhập câu hỏi cần giải đáp nhé!";
        }

        StringBuilder context = new StringBuilder();
        CourseLesson lesson = null;
        Document doc = null;

        if (lessonId != null) {
            lesson = lessonRepo.findById(lessonId).orElse(null);
            if (lesson != null) {
                context.append("Bài giảng hiện tại: ").append(lesson.getTitle()).append("\n");
                if (lesson.getCourse() != null) {
                    context.append("Khóa học: ").append(lesson.getCourse().getTitle()).append("\n");
                    if (lesson.getCourse().getSubjectName() != null) {
                        context.append("Môn học: ").append(lesson.getCourse().getSubjectName()).append("\n");
                    }
                }
                if (lesson.getContent() != null && !lesson.getContent().isBlank()) {
                    context.append("Nội dung lý thuyết:\n").append(lesson.getContent()).append("\n");
                }
                if (lesson.getVideoUrl() != null && !lesson.getVideoUrl().isBlank()) {
                    context.append("Nguồn video: ").append(lesson.getVideoType())
                            .append(" (").append(lesson.getVideoUrl()).append(")\n");
                }
                var interactions = interactionRepo.findByLessonOrderByTimestampSecondsAsc(lesson);
                if (!interactions.isEmpty()) {
                    context.append("Các câu hỏi tương tác có trong video:\n");
                    for (int i = 0; i < Math.min(interactions.size(), 8); i++) {
                        var vi = interactions.get(i);
                        context.append("- [").append(vi.getFormattedTimestamp()).append("] ")
                                .append(vi.getQuestion()).append("\n");
                    }
                }
            }
        }

        if (documentId != null) {
            doc = docRepo.findById(documentId).orElse(null);
            if (doc != null && canAccessDocument(user, doc)) {
                context.append("Tài liệu đang xem trước: ").append(doc.getTitle())
                        .append(" (Định dạng: ").append(doc.getFileType()).append(")\n");
            } else {
                doc = null;
            }
        } else if (documentTitleFallback != null && !documentTitleFallback.isBlank()) {
            context.append("Tài liệu đang xem trước: ").append(documentTitleFallback).append("\n");
        }

        String apiKey = resolveApiKey();
        String docPartJson = null;
        if (doc != null) {
            docPartJson = loadDocumentContent(doc, context);
        }
        if (!apiKey.isBlank()) {
            List<String> models = Arrays.stream(configuredModels.split(","))
                    .map(String::trim)
                    .filter(s -> !s.isEmpty())
                    .toList();

            // 1. Thử gửi kèm dữ liệu hình ảnh / video / tệp tài liệu thực tế
            String mediaPartJson = docPartJson != null ? docPartJson
                    : buildVideoMediaPartJson(lesson, videoTimestamp, frameBase64);
            if (mediaPartJson != null) {
                String mediaPayload = buildGeminiPayload(userMessage, context.toString(), history, mediaPartJson, true);
                List<String> fastModels = models.size() > 2 ? models.subList(0, 2) : models;
                String mediaReply = callGeminiModels(fastModels, apiKey, mediaPayload, 22, true);
                if (mediaReply != null) {
                    return mediaReply;
                }
                log.warn("Gemini multimodal video call failed for lesson {}, falling back to text-only.", lesson != null ? lesson.getId() : null);
            }

            // 2. Fallback gọi dạng văn bản nếu không có video hoặc video không công khai / quá thời gian
            String textPayload = buildGeminiPayload(userMessage, context.toString(), history, null, false);
            String textReply = callGeminiModels(models, apiKey, textPayload, 15, false);
            if (textReply != null) {
                return textReply;
            }
        }

        return buildLocalContextualReply(userMessage, lesson, doc, documentTitleFallback);
    }

    /**
     * Đọc nội dung thật của tài liệu: PDF gửi trực tiếp (inline_data) cho Gemini,
     * DOCX/TXT trích xuất văn bản đưa vào ngữ cảnh. Trả về part JSON nếu là PDF, ngược lại null.
     */
    private String loadDocumentContent(Document doc, StringBuilder context) {
        String url = doc.getFileUrl();
        if (url == null || !url.startsWith("/uploads/")) return null;
        try {
            Path root = Paths.get(uploadDir).toAbsolutePath().normalize();
            Path target = root.resolve(url.substring("/uploads/".length())).normalize();
            if (!target.startsWith(root) || !Files.exists(target)) return null;
            String lower = target.getFileName().toString().toLowerCase();
            long size = Files.size(target);

            if (lower.endsWith(".pdf")) {
                if (size > 0 && size <= 14L * 1024 * 1024) {
                    context.append("(Toàn bộ nội dung tài liệu PDF được đính kèm trực tiếp, hãy đọc và trả lời dựa trên đó.)\n");
                    String b64 = Base64.getEncoder().encodeToString(Files.readAllBytes(target));
                    return "{\"inline_data\":{\"mime_type\":\"application/pdf\",\"data\":\"" + b64 + "\"}}";
                }
                return null;
            }

            String text = null;
            if (lower.endsWith(".docx")) {
                text = extractDocxText(target);
            } else if (lower.endsWith(".txt") || lower.endsWith(".md") || lower.endsWith(".csv")) {
                text = Files.readString(target, java.nio.charset.StandardCharsets.UTF_8);
            }
            if (text != null && !text.isBlank()) {
                if (text.length() > 60000) text = text.substring(0, 60000);
                context.append("Nội dung tài liệu:\n").append(text).append("\n");
            }
        } catch (Exception ex) {
            log.warn("Could not read document for Gemini: {}", ex.getMessage());
        }
        return null;
    }

    private String extractDocxText(Path file) throws java.io.IOException {
        try (java.util.zip.ZipFile zip = new java.util.zip.ZipFile(file.toFile())) {
            java.util.zip.ZipEntry entry = zip.getEntry("word/document.xml");
            if (entry == null) return null;
            String xml = new String(zip.getInputStream(entry).readAllBytes(), java.nio.charset.StandardCharsets.UTF_8);
            xml = xml.replaceAll("</w:p>", "\n").replaceAll("<w:tab/>", "\t").replaceAll("<w:br/>", "\n");
            String text = xml.replaceAll("<[^>]+>", "");
            return text.replace("&lt;", "<").replace("&gt;", ">").replace("&quot;", "\"")
                    .replace("&apos;", "'").replace("&amp;", "&").trim();
        }
    }

    private String callGeminiModels(List<String> models, String apiKey, String payload, int timeoutSeconds, boolean stopOnClientError) {
        for (String model : models) {
            try {
                HttpRequest req = HttpRequest.newBuilder()
                        .uri(URI.create("https://generativelanguage.googleapis.com/v1beta/models/" + model + ":generateContent?key=" + apiKey))
                        .header("Content-Type", "application/json")
                        .timeout(Duration.ofSeconds(timeoutSeconds))
                        .POST(HttpRequest.BodyPublishers.ofString(payload))
                        .build();

                HttpResponse<String> res = httpClient.send(req, HttpResponse.BodyHandlers.ofString());
                int code = res.statusCode();
                if (code == 200) {
                    String extracted = extractFirstTextField(res.body());
                    if (extracted != null && !extracted.isBlank()) {
                        return extracted;
                    }
                } else {
                    log.warn("Gemini model {} returned HTTP {}: {}", model, code,
                            res.body() != null && res.body().length() > 300 ? res.body().substring(0, 300) : res.body());
                    // Nếu lỗi do video không hợp lệ/riêng tư (400/403) thì fallback ngay thay vì thử lại nhiều model
                    if (stopOnClientError && (code == 400 || code == 403)) {
                        return null;
                    }
                }
            } catch (Exception ex) {
                log.warn("Gemini model {} call failed: {}", model, ex.getMessage());
            }
        }
        return null;
    }

    private String buildVideoMediaPartJson(CourseLesson lesson, Integer videoTimestamp, String frameBase64) {
        // Ưu tiên ảnh chụp khung hình trực tiếp từ HTML5 <video> (chính xác đúng giây học viên dừng)
        if (frameBase64 != null && !frameBase64.isBlank()) {
            String mime = "image/jpeg";
            String b64 = frameBase64.trim();
            if (b64.startsWith("data:")) {
                int comma = b64.indexOf(',');
                if (comma > 0) {
                    String header = b64.substring(5, comma);
                    int semi = header.indexOf(';');
                    if (semi > 0) mime = header.substring(0, semi);
                    b64 = b64.substring(comma + 1);
                }
            }
            if (b64.length() > 100 && b64.length() <= 2_000_000) {
                return "{\"inline_data\":{\"mime_type\":\"" + escapeJson(mime) + "\",\"data\":\"" + b64 + "\"}}";
            }
        }

        if (lesson == null || lesson.getVideoUrl() == null || lesson.getVideoUrl().isBlank()) {
            return null;
        }

        // Video YouTube: cắt đoạn ngắn quanh mốc thời gian (-15s đến +10s) để AI xử lý nhanh hơn nhiều
        if (lesson.getVideoType() == CourseLesson.VideoType.YOUTUBE) {
            String watchUrl = normalizeYoutubeUrl(lesson.getVideoUrl());
            if (watchUrl == null) return null;

            if (videoTimestamp != null && videoTimestamp > 0) {
                int startSec = Math.max(0, videoTimestamp - 15);
                int endSec = videoTimestamp + 10;
                if (lesson.getDurationSeconds() > 0) {
                    endSec = Math.min(lesson.getDurationSeconds(), endSec);
                }
                if (endSec > startSec) {
                    return "{\"file_data\":{\"file_uri\":\"" + escapeJson(watchUrl) + "\"},"
                            + "\"video_metadata\":{\"start_offset\":\"" + startSec + "s\",\"end_offset\":\"" + endSec + "s\"}}";
                }
            } else {
                // Không có mốc giây -> chỉ đọc 60 giây đầu để tránh tải video quá dài gây chậm
                int endSec = lesson.getDurationSeconds() > 0 ? Math.min(60, lesson.getDurationSeconds()) : 60;
                return "{\"file_data\":{\"file_uri\":\"" + escapeJson(watchUrl) + "\"},"
                        + "\"video_metadata\":{\"start_offset\":\"0s\",\"end_offset\":\"" + endSec + "s\"}}";
            }
            return "{\"file_data\":{\"file_uri\":\"" + escapeJson(watchUrl) + "\"}}";
        }

        // Video tải lên cục bộ: ưu tiên ảnh chụp khung hình từ client; chỉ gửi nguyên file nếu <= 5MB
        if (lesson.getVideoType() == CourseLesson.VideoType.UPLOAD && lesson.getVideoUrl().startsWith("/uploads/")) {
            try {
                Path root = Paths.get(uploadDir).toAbsolutePath().normalize();
                Path target = root.resolve(lesson.getVideoUrl().substring("/uploads/".length())).normalize();
                if (target.startsWith(root) && Files.exists(target)) {
                    long size = Files.size(target);
                    if (size > 0 && size <= 5L * 1024 * 1024) {
                        String lower = target.getFileName().toString().toLowerCase();
                        String mime = lower.endsWith(".webm") ? "video/webm" : "video/mp4";
                        String b64 = Base64.getEncoder().encodeToString(Files.readAllBytes(target));
                        return "{\"inline_data\":{\"mime_type\":\"" + mime + "\",\"data\":\"" + b64 + "\"}}";
                    }
                }
            } catch (Exception ex) {
                log.warn("Could not read local video file for Gemini: {}", ex.getMessage());
            }
        }
        return null;
    }

    private String normalizeYoutubeUrl(String url) {
        if (url == null || url.isBlank()) return null;
        String s = url.trim();
        String id = null;
        if (s.contains("v=")) {
            id = s.substring(s.indexOf("v=") + 2);
            int amp = id.indexOf('&');
            if (amp > 0) id = id.substring(0, amp);
        } else if (s.contains("youtu.be/")) {
            id = s.substring(s.indexOf("youtu.be/") + 9);
            int q = id.indexOf('?');
            if (q > 0) id = id.substring(0, q);
        } else if (s.contains("/embed/")) {
            id = s.substring(s.indexOf("/embed/") + 7);
            int q = id.indexOf('?');
            if (q > 0) id = id.substring(0, q);
        } else if (s.contains("/shorts/")) {
            id = s.substring(s.indexOf("/shorts/") + 8);
            int q = id.indexOf('?');
            if (q > 0) id = id.substring(0, q);
        }
        if (id == null || id.isBlank()) return null;
        id = id.replaceAll("[^a-zA-Z0-9_-]", "");
        return id.length() >= 6 ? "https://www.youtube.com/watch?v=" + id : null;
    }

    private String resolveApiKey() {
        String dbKey = settingRepo.findById("gemini_api_key")
                .map(SiteSetting::getValue)
                .map(String::trim)
                .orElse("");
        if (!dbKey.isBlank()) return dbKey;

        String envKey = System.getenv("GEMINI_API_KEY");
        if (envKey != null && !envKey.trim().isBlank()) return envKey.trim();

        return configuredApiKey != null ? configuredApiKey.trim() : "";
    }

    private String buildGeminiPayload(String userMessage,
                                      String contextText,
                                      List<Map<String, String>> history,
                                      String mediaPartJson,
                                      boolean hasMedia) {
        String mediaNote = hasMedia
                ? "5. Hệ thống ĐÃ ĐÍNH KÈM TRỰC TIẾP video bài giảng (hoặc khung hình tại đúng mốc thời gian học viên đang xem). Hãy quan sát/nghe trực tiếp nội dung trên màn hình, bảng viết, công thức và lời giảng để trả lời chính xác, KHÔNG nói rằng hệ thống chưa có phụ đề.\n"
                : "5. Với các câu hỏi mở rộng, bài tập tự chọn hoặc kiến thức ngoài mô tả ngắn của video, hãy chủ động vận dụng kiến thức chuyên môn để giải đáp đầy đủ và chính xác; nếu thực sự không có dữ liệu video/hình ảnh đính kèm cho mốc thời gian cụ thể thì nói ngắn gọn và giải thích phần kiến thức trọng tâm tương ứng.\n";

        String sysText = "Bạn là Trợ lý AI gia sư thông minh của nền tảng LMS LearnX.\n"
                + "Nguyên tắc trả lời:\n"
                + "1. Trả lời bằng tiếng Việt tự nhiên, rõ ràng, dễ hiểu và có cấu trúc (tiêu đề ngắn, gạch đầu dòng, in đậm ý chính, kết luận rõ ràng).\n"
                + "2. Công thức toán/lý/hóa viết chuẩn LaTeX bằng `$...$` (nội dòng) hoặc `$$...$$` (khối riêng).\n"
                + "3. Khi học viên hỏi về bài giảng video hoặc tài liệu đang mở, hãy ưu tiên dựa vào dữ liệu hình ảnh/video và ngữ cảnh học tập bên dưới.\n"
                + "4. Giải thích từng bước mạch lạc, dễ theo dõi như gia sư đang giảng trực tiếp.\n"
                + mediaNote
                + (contextText.isBlank() ? "" : "\n--- NGỮ CẢNH HỌC TẬP HIỆN TẠI ---\n" + contextText + "--------------------------------");

        StringBuilder contents = new StringBuilder("[");
        boolean hasItem = false;

        if (history != null && !history.isEmpty()) {
            int start = Math.max(0, history.size() - 8);
            for (int i = start; i < history.size(); i++) {
                Map<String, String> turn = history.get(i);
                if (turn == null) continue;
                String role = "model".equalsIgnoreCase(turn.get("role")) ? "model" : "user";
                String text = turn.get("text");
                if (text == null || text.isBlank()) continue;
                if (text.length() > 2000) text = text.substring(0, 2000);
                if (hasItem) contents.append(",");
                contents.append("{\"role\":\"").append(role)
                        .append("\",\"parts\":[{\"text\":\"").append(escapeJson(text)).append("\"}]}");
                hasItem = true;
            }
        }

        if (hasItem) contents.append(",");
        contents.append("{\"role\":\"user\",\"parts\":[");
        if (mediaPartJson != null && !mediaPartJson.isBlank()) {
            contents.append(mediaPartJson).append(",");
        }
        contents.append("{\"text\":\"").append(escapeJson(userMessage)).append("\"}]}]");

        return "{\"system_instruction\":{\"parts\":[{\"text\":\"" + escapeJson(sysText) + "\"}]},"
                + "\"contents\":" + contents
                + ",\"generationConfig\":{\"temperature\":0.5,\"maxOutputTokens\":4096}}";
    }

    private boolean canAccessDocument(User user, Document doc) {
        if (user.getRole() == User.Role.ADMIN || user.getRole() == User.Role.TEACHER) return true;
        if (doc.isPublic()) return true;
        return doc.getSchoolClass() != null
                && doc.getSchoolClass().getStudents().stream()
                .anyMatch(student -> student.getId().equals(user.getId()));
    }

    private String buildLocalContextualReply(String msg, CourseLesson lesson, Document doc, String docTitleFallback) {
        String lower = msg.toLowerCase().trim();
        String activeDocTitle = doc != null ? doc.getTitle()
                : (docTitleFallback != null && !docTitleFallback.isBlank() ? docTitleFallback.trim() : null);

        if (activeDocTitle != null && lesson == null) {
            String fmt = (doc != null && doc.getFileType() != null) ? doc.getFileType() : "Tài liệu";
            if (lower.contains("tóm tắt") || lower.contains("trọng tâm") || lower.contains("ý chính")) {
                return "Tóm tắt định hướng đọc tài liệu \"" + activeDocTitle + "\" (" + fmt + "):\n"
                        + "1. Đọc lướt mục lục/tiêu đề chính để nắm khung kiến thức tổng quan.\n"
                        + "2. Tập trung các khái niệm định nghĩa, sơ đồ minh họa và ví dụ mẫu.\n"
                        + "3. Ghi chú lại những phần cần hỏi thêm giảng viên.";
            }
            return "Mình đã ghi nhận câu hỏi \"" + msg + "\" khi bạn đang xem tài liệu \"" + activeDocTitle
                    + "\". (Hiện kết nối Gemini AI tạm thời bận, bạn thử gửi lại sau vài giây nhé.)";
        }

        if (lesson != null) {
            String title = lesson.getTitle();
            String content = (lesson.getContent() != null && !lesson.getContent().isBlank())
                    ? lesson.getContent().trim()
                    : "Bài học này hiện chưa có phần mô tả văn bản chi tiết.";
            return "Mình đã ghi nhận câu hỏi của bạn về bài \"" + title + "\".\n"
                    + "Nội dung liên quan trong bài học:\n" + content
                    + "\n\n(Hiện kết nối Gemini AI tạm thời bận, bạn thử gửi lại sau vài giây nhé.)";
        }

        return "Hiện kết nối tới Gemini AI đang bận, bạn vui lòng thử lại sau ít giây nhé.";
    }

    private String escapeJson(String s) {
        StringBuilder sb = new StringBuilder(s.length() + 16);
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            switch (c) {
                case '\\' -> sb.append("\\\\");
                case '"' -> sb.append("\\\"");
                case '\n' -> sb.append("\\n");
                case '\r' -> {}
                case '\t' -> sb.append("\\t");
                default -> {
                    if (c < 0x20) sb.append(String.format("\\u%04x", (int) c));
                    else sb.append(c);
                }
            }
        }
        return sb.toString();
    }

    private String extractFirstTextField(String json) {
        int idx = json.indexOf("\"text\"");
        while (idx >= 0) {
            int colon = json.indexOf(':', idx + 6);
            if (colon < 0) return null;
            int pos = colon + 1;
            while (pos < json.length() && Character.isWhitespace(json.charAt(pos))) pos++;
            if (pos < json.length() && json.charAt(pos) == '"') {
                StringBuilder out = new StringBuilder();
                boolean esc = false;
                for (int i = pos + 1; i < json.length(); i++) {
                    char c = json.charAt(i);
                    if (esc) {
                        switch (c) {
                            case 'n' -> out.append('\n');
                            case 't' -> out.append('\t');
                            case 'r' -> {}
                            case '"' -> out.append('"');
                            case '\\' -> out.append('\\');
                            case 'u' -> {
                                if (i + 4 < json.length()) {
                                    String hex = json.substring(i + 1, i + 5);
                                    try {
                                        out.append((char) Integer.parseInt(hex, 16));
                                        i += 4;
                                    } catch (NumberFormatException ignored) {
                                        out.append('u');
                                    }
                                }
                            }
                            default -> out.append(c);
                        }
                        esc = false;
                    } else if (c == '\\') {
                        esc = true;
                    } else if (c == '"') {
                        return out.toString();
                    } else {
                        out.append(c);
                    }
                }
                return out.toString();
            }
            idx = json.indexOf("\"text\"", idx + 6);
        }
        return null;
    }
}
