package com.doan.service;

import com.doan.entity.CourseLesson;
import com.doan.entity.Document;
import com.doan.entity.SiteSetting;
import com.doan.entity.User;
import com.doan.repository.CourseLessonRepository;
import com.doan.repository.DocumentRepository;
import com.doan.repository.SiteSettingRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;

/**
 * Trợ lý AI học tập (tương đương AIChatController.php trong dự án mẫu).
 * - Khi có GEMINI_API_KEY (trong Cài đặt Admin hoặc biến môi trường), gọi trực tiếp Google Gemini REST API.
 * - Khi chưa cấu hình API key, sử dụng chế độ Trợ giảng Ngữ cảnh thông minh dựa trên nội dung bài học/tài liệu hiện tại.
 */
@Service
@RequiredArgsConstructor
public class GeminiAiService {

    private final SiteSettingRepository settingRepo;
    private final CourseLessonRepository lessonRepo;
    private final DocumentRepository docRepo;

    private HttpClient httpClient() {
        return HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(10))
                .build();
    }

    public String ask(String userMessage, Long lessonId, Long documentId, User user) {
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
                }
                if (lesson.getContent() != null && !lesson.getContent().isBlank()) {
                    context.append("Nội dung lý thuyết:\n").append(lesson.getContent()).append("\n");
                }
            }
        }

        if (documentId != null) {
            doc = docRepo.findById(documentId).orElse(null);
            if (doc != null && canAccessDocument(user, doc)) {
                context.append("Tài liệu đang xem: ").append(doc.getTitle())
                        .append(" (Định dạng: ").append(doc.getFileType()).append(")\n");
            } else {
                doc = null;
            }
        }

        String apiKey = settingRepo.findById("gemini_api_key")
                .map(SiteSetting::getValue)
                .filter(v -> !v.isBlank())
                .orElseGet(() -> {
                    String env = System.getenv("GEMINI_API_KEY");
                    return env != null ? env.trim() : "";
                });

        if (!apiKey.isBlank()) {
            try {
                String prompt = "Bạn là Trợ lý AI học tập của hệ thống LearnX. Hãy trả lời ngắn gọn, dễ hiểu bằng tiếng Việt.\n"
                        + (context.length() > 0 ? "\n--- NGỮ CẢNH HỌC TẬP ---\n" + context + "------------------------\n\n" : "")
                        + "Câu hỏi học viên: " + userMessage;

                String escaped = escapeJson(prompt);
                String payload = "{\"contents\":[{\"parts\":[{\"text\":\"" + escaped + "\"}]}]}";

                HttpRequest req = HttpRequest.newBuilder()
                        .uri(URI.create("https://generativelanguage.googleapis.com/v1beta/models/gemini-2.5-flash:generateContent?key=" + apiKey))
                        .header("Content-Type", "application/json")
                        .timeout(Duration.ofSeconds(25))
                        .POST(HttpRequest.BodyPublishers.ofString(payload))
                        .build();

                HttpResponse<String> res = httpClient().send(req, HttpResponse.BodyHandlers.ofString());
                if (res.statusCode() == 200) {
                    String extracted = extractFirstTextField(res.body());
                    if (extracted != null && !extracted.isBlank()) {
                        return extracted;
                    }
                }
            } catch (Exception ignored) {
                // Chuyển mượt sang trợ giảng nội bộ nếu mạng lỗi hoặc key hết hạn
            }
        }

        return buildLocalContextualReply(userMessage, lesson, doc);
    }

    private boolean canAccessDocument(User user, Document doc) {
        if (user.getRole() == User.Role.ADMIN || user.getRole() == User.Role.TEACHER) return true;
        if (doc.isPublic()) return true;
        return doc.getSchoolClass() != null
                && doc.getSchoolClass().getStudents().stream()
                .anyMatch(student -> student.getId().equals(user.getId()));
    }

    private String buildLocalContextualReply(String msg, CourseLesson lesson, Document doc) {
        String lower = msg.toLowerCase();
        StringBuilder sb = new StringBuilder();

        if (lesson != null) {
            sb.append("Dựa trên bài học **").append(lesson.getTitle()).append("**:\n\n");
            if (lesson.getContent() != null && !lesson.getContent().isBlank()) {
                sb.append(lesson.getContent()).append("\n\n");
            }
            sb.append("Gợi ý ôn tập:\n")
              .append("• Xem kỹ video bài giảng và bấm trả lời các câu hỏi tương tác bên dưới.\n")
              .append("• Nếu vẫn còn thắc mắc ở mốc thời gian cụ thể, bạn có thể gửi bình luận tại mục Hỏi đáp để giảng viên giải đáp chi tiết.");
            return sb.toString();
        }

        if (doc != null) {
            return "Tài liệu **" + doc.getTitle() + "** thuộc định dạng `" + doc.getFileType()
                    + "`. Bạn có thể bấm Xem trước hoặc Tải về để đọc toàn bộ nội dung chi tiết.";
        }

        if (lower.contains("thi") || lower.contains("kiểm tra") || lower.contains("ôn luyện")) {
            return "Bạn có thể vào mục **Kỳ thi & Ôn luyện** để làm đề trắc nghiệm. Trước khi bắt đầu làm bài, hệ thống sẽ hiển thị màn hình xác nhận báo danh và bắt đầu đếm ngược thời gian.";
        }
        if (lower.contains("bài tập") || lower.contains("nộp")) {
            return "Tại mục **Bài tập về nhà**, hệ thống hỗ trợ cả 2 hình thức: nộp tệp/văn bản tự luận và điền phiếu trả lời trắc nghiệm chấm điểm tự động.";
        }
        if (lower.contains("lớp") || lower.contains("mã")) {
            return "Để tham gia lớp học, bạn vào **Lớp học của tôi** và nhập mã lớp do giáo viên cung cấp (ví dụ mã demo: `JAVA2026` hoặc `CSDL2026`).";
        }

        return "Xin chào! Tôi là Trợ lý học tập LearnX. Bạn có thể hỏi tôi về bài giảng đang học, cách làm bài thi, nộp bài tập, hoặc cấu hình `GEMINI_API_KEY` trong trang **Admin → Cài đặt** để kết nối trực tiếp mô hình Gemini AI.";
    }

    private String escapeJson(String s) {
        return s.replace("\\", "\\\\")
                .replace("\"", "\\\"")
                .replace("\n", "\\n")
                .replace("\r", "");
    }

    private String extractFirstTextField(String json) {
        int idx = json.indexOf("\"text\":");
        if (idx < 0) return null;
        int startQuote = json.indexOf('"', idx + 7);
        if (startQuote < 0) return null;
        StringBuilder out = new StringBuilder();
        boolean esc = false;
        for (int i = startQuote + 1; i < json.length(); i++) {
            char c = json.charAt(i);
            if (esc) {
                if (c == 'n') out.append('\n');
                else if (c == 't') out.append('\t');
                else if (c != 'r') out.append(c);
                esc = false;
            } else if (c == '\\') {
                esc = true;
            } else if (c == '"') {
                break;
            } else {
                out.append(c);
            }
        }
        return out.toString();
    }
}
