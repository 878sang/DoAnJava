# Đề thi, Ôn luyện trực tuyến, Nhập đề Word & Chống gian lận

## Cài đặt
- `pom.xml` thêm thư viện **Apache POI 5.5.1** (`poi-ooxml`) để đọc/tạo file Word. Chạy lại `mvnw clean package` (hoặc Reload Maven trong IDE).
- CSDL: `spring.jpa.hibernate.ddl-auto=update` tự thêm cột/bảng mới. Nếu tạo CSDL bằng tay, dùng `database.sql` đã cập nhật (thêm cột cho `exams`, `exam_attempts` và bảng `cheat_logs`).
- File Word mẫu: `mau-de-thi.docx` (hoặc nút **Tải file Word mẫu** trong trang Đề thi).

## 1. Đề thi (giáo viên – `/teacher/exams`)
- Tạo đề: loại (Kiểm tra / Ôn luyện), thời gian, số lượt, lớp, **giờ mở – giờ đóng đề**, **mã vào thi**, và có thể **đính kèm file Word để nhập câu hỏi ngay**.
- Trang chi tiết đề: cấu hình đầy đủ, thêm câu hỏi (tối đa 6 phương án), **sửa câu hỏi tại chỗ**, xóa câu / xóa tất cả, cảnh báo câu chưa có đáp án đúng.
- Thống kê: số bài, điểm TB / cao / thấp (hệ 10), tỉ lệ đạt, **phổ điểm**, **tỉ lệ làm đúng từng câu**, số lượt có vi phạm.
- Bảng lượt làm bài: thời gian làm, điểm, số vi phạm, hình thức nộp (tự nộp / hết giờ / vi phạm / GV thu), nút **Chi tiết**, **Thu bài**, **Hủy lượt** (cho làm lại).
- **Xuất điểm CSV** (mở được bằng Excel, đúng tiếng Việt).

## 2. Ôn luyện trực tuyến (học sinh – `/student/exams`)
- Với đề loại **Ôn luyện**: nút **Ôn luyện** mở chế độ làm từng câu, **chấm ngay**, hiện đáp án đúng + lời giải, không giới hạn lượt.
- Luyện nhanh 10 / 20 câu ngẫu nhiên hoặc toàn bộ xáo trộn; thanh tiến độ, bảng câu đúng/sai, **làm lại các câu sai**, phím tắt 1–6 / Enter.
- **Lưu kết quả vào lịch sử** (không tính vào số lượt thi).
- **Ôn lại câu sai**: gom các câu trắc nghiệm đã làm sai ở những lần thi trước (chỉ những đề đã được phép xem đáp án).

## 3. Nhập đề từ Word (.docx)
- Nút **Nhập đề từ Word / Text** → chọn file → hệ thống đọc file, hiện **văn bản để sửa** và **bản xem trước** từng câu, rồi mới nhập.
- Nhận diện đáp án đúng khi: **gạch chân**, **tô màu chữ**, **tô nền (highlight)**, đáp án duy nhất **in đậm**, dấu `*` phía trước, dòng `Đáp án: B` / `Đáp án: A, C` (nhiều đáp án), hoặc **BẢNG ĐÁP ÁN** cuối đề (`1.A 2.C ...`).
- Hỗ trợ: 4 phương án trên một dòng (cách nhau bằng tab), câu hỏi trong bảng, danh sách đánh số tự động của Word, dòng `Giải thích:`; câu không có phương án → tự luận; phần tiêu đề trước "Câu 1" được bỏ qua.
- Chưa hỗ trợ: file `.doc` cũ (lưu lại thành `.docx`), hình ảnh / công thức (sẽ có dòng nhắc bổ sung thủ công).

## 4. Chống gian lận
- **Giờ thi tính phía máy chủ**: tải lại trang không reset đồng hồ; hết giờ hệ thống tự thu bài; nộp trễ chỉ chấm bản đã tự lưu trước khi hết giờ.
- **Tự lưu bài làm** mỗi lần chọn đáp án (và định kỳ); mất mạng/tắt trình duyệt có thể mở lại làm tiếp.
- **Tráo câu/đáp án cố định theo từng lượt** (lưu thứ tự, F5 không đổi đề).
- **Một tab / một thiết bị**: mở bài thi ở nơi khác sẽ khóa cửa sổ cũ.
- Khi bật *Giám sát*: ghi nhận chuyển tab, rời cửa sổ, sao chép/dán, chuột phải, phím tắt DevTools (F12, Ctrl+Shift+I…), in / PrintScreen; chặn bôi đen; **hình mờ tên + mã học sinh** trên màn hình.
- **Bắt buộc toàn màn hình** (tuỳ chọn), thoát ra bị ghi nhận và che bài thi.
- **Tự động thu bài sau N lần vi phạm** (cấu hình theo đề).
- **Nhật ký vi phạm** chi tiết theo thời gian + IP, trình duyệt trong trang *Chi tiết bài làm* của giáo viên.
- Kiểm tra quyền: học sinh chỉ xem/nộp bài của chính mình; cần **mã vào thi** nếu có; chỉ thi trong khung giờ mở đề.
- **Không lộ đáp án**: đề kiểm tra chỉ công bố đáp án khi học sinh đã dùng hết lượt và (nếu có) sau giờ đóng đề.

## Tệp mới / thay đổi chính
- Mới: `controller/TeacherExamController`, `StudentExamController`, `StudentExamApiController`, `service/ExamSessionService`, `service/WordExamImportService`, `entity/CheatLog`, `repository/CheatLogRepository`, `repository/AttemptAnswerRepository`, `templates/student/practice.html`, `templates/teacher/attempt-detail.html`.
- Sửa: `Exam`, `ExamAttempt`, `ExamAttemptRepository`, `ExamTextImportService`, `TeacherController` & `StudentController` (chuyển phần đề thi sang controller mới), `ApiController` (bỏ API cảnh báo cũ), các template đề thi.
