package com.doan.service;

import org.apache.poi.xwpf.usermodel.*;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Đọc đề thi từ file Word (.docx) và chuyển thành văn bản theo định dạng mà
 * {@link ExamTextImportService} hiểu được.
 *
 * Nhận diện đáp án đúng trong Word theo các cách giáo viên hay dùng:
 *  - Dấu * trước đáp án, dòng "Đáp án: B" hoặc bảng đáp án cuối đề (xử lý ở bộ phân tích văn bản)
 *  - Đáp án được GẠCH CHÂN, TÔ MÀU CHỮ (đỏ, xanh...) hoặc TÔ NỀN (highlight)
 *  - Đáp án duy nhất được IN ĐẬM trong câu (khi không có dấu hiệu nào khác)
 * Hỗ trợ nhiều đáp án trên cùng một dòng (A. ...  B. ...  C. ...  D. ...), đáp án nằm trong bảng
 * và danh sách đánh số tự động của Word.
 */
@Service
public class WordExamImportService {

    private static final Pattern OPTION_LABEL = Pattern.compile("(?<![\\p{L}\\p{N}])(\\*?)([A-F])\\s*[.):]\\s*",
            Pattern.UNICODE_CASE);
    private static final Pattern STARTS_WITH_OPTION = Pattern.compile("^\\*?\\s*[A-F]\\s*[.):]\\s*\\S");
    private static final Pattern STARTS_WITH_QUESTION = Pattern.compile(
            "^(?:Câu(?:\\s+số)?|Question|Bài)\\s*\\d+|^\\d+\\s*[.:)/]\\s+", Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);

    /** Một dòng sau khi đọc từ Word. */
    private static final class Line {
        String text;
        boolean option;
        boolean marked;   // gạch chân / màu / highlight
        boolean bold;
        Line(String text) { this.text = text; }
    }

    public String extractText(MultipartFile file) throws IOException {
        String name = file.getOriginalFilename() == null ? "" : file.getOriginalFilename().toLowerCase(Locale.ROOT);
        if (name.endsWith(".txt")) {
            return new String(file.getBytes(), StandardCharsets.UTF_8);
        }
        if (name.endsWith(".doc")) {
            throw new IllegalArgumentException("File .doc (Word 97-2003) chưa được hỗ trợ. Hãy mở file trong Word và chọn Lưu thành .docx.");
        }
        if (!name.endsWith(".docx")) {
            throw new IllegalArgumentException("Chỉ hỗ trợ file Word .docx hoặc file văn bản .txt.");
        }
        try (InputStream in = file.getInputStream(); XWPFDocument doc = new XWPFDocument(in)) {
            return extractText(doc);
        } catch (org.apache.poi.EmptyFileException | org.apache.poi.openxml4j.exceptions.NotOfficeXmlFileException e) {
            throw new IllegalArgumentException("File Word không hợp lệ hoặc bị hỏng.");
        }
    }

    String extractText(XWPFDocument doc) {
        List<Line> lines = new ArrayList<>();
        NumberingState numbering = new NumberingState();
        for (IBodyElement el : doc.getBodyElements()) {
            if (el instanceof XWPFParagraph p) {
                readParagraph(p, lines, numbering);
            } else if (el instanceof XWPFTable t) {
                for (XWPFTableRow row : t.getRows()) {
                    for (XWPFTableCell cell : row.getTableCells()) {
                        for (XWPFParagraph p : cell.getParagraphs()) readParagraph(p, lines, numbering);
                    }
                }
            }
        }
        applyBoldFallback(lines);

        StringBuilder sb = new StringBuilder();
        for (Line l : lines) {
            String t = l.text;
            if (l.option && l.marked && !t.startsWith("*")) t = "*" + t;
            sb.append(t).append('\n');
        }
        return sb.toString().trim();
    }

    /** Theo dõi danh sách đánh số tự động của Word (1, 2, 3... cho câu hỏi; A, B, C... cho đáp án). */
    private static final class NumberingState {
        int questionNo = 0;
        int optionNo = 0;
    }

    private void readParagraph(XWPFParagraph p, List<Line> out, NumberingState numbering) {
        StringBuilder text = new StringBuilder();
        List<Boolean> marks = new ArrayList<>();
        List<Boolean> bolds = new ArrayList<>();
        boolean hasPicture = false;

        for (XWPFRun run : p.getRuns()) {
            String t = run.text();
            if (!run.getEmbeddedPictures().isEmpty()) hasPicture = true;
            if (t == null || t.isEmpty()) continue;
            boolean marked = isMarked(run);
            boolean bold = run.isBold();
            for (int i = 0; i < t.length(); i++) {
                marks.add(marked);
                bolds.add(bold);
            }
            text.append(t);
        }

        String raw = text.toString().replace('\u00A0', ' ').replace('\u000B', ' ');
        if (raw.isBlank()) {
            if (hasPicture) out.add(new Line("[Hình ảnh trong Word – cần bổ sung thủ công]"));
            return;
        }

        // Bỏ khoảng trắng đầu/cuối dòng (giữ mảng đánh dấu khớp từng ký tự)
        String trimmed = raw.trim();
        int lead = raw.indexOf(trimmed);
        marks = new ArrayList<>(marks.subList(lead, lead + trimmed.length()));
        bolds = new ArrayList<>(bolds.subList(lead, lead + trimmed.length()));
        raw = trimmed;

        // Danh sách đánh số tự động: thêm lại "Câu N:" hoặc "A." mà Word không lưu trong văn bản
        if (p.getNumID() != null && !STARTS_WITH_OPTION.matcher(raw).find()
                && !STARTS_WITH_QUESTION.matcher(raw).find()) {
            String fmt = p.getNumFmt();
            String prefix = null;
            if (fmt != null && (fmt.equalsIgnoreCase("upperLetter") || fmt.equalsIgnoreCase("lowerLetter"))) {
                prefix = (char) ('A' + Math.min(numbering.optionNo++, 5)) + ". ";
            } else if (fmt != null && fmt.equalsIgnoreCase("decimal")) {
                numbering.questionNo++;
                prefix = "Câu " + numbering.questionNo + ": ";
            }
            if (prefix != null) {
                raw = prefix + raw;
                marks.addAll(0, repeat(false, prefix.length()));
                bolds.addAll(0, repeat(false, prefix.length()));
            }
        }

        if (STARTS_WITH_QUESTION.matcher(raw).find()) numbering.optionNo = 0;

        if (!STARTS_WITH_OPTION.matcher(raw).find()) {
            out.add(new Line(raw.replace('\t', ' ').replaceAll("\\s{2,}", " ")));
            if (hasPicture) out.add(new Line("[Hình ảnh trong Word – cần bổ sung thủ công]"));
            return;
        }

        // Tách các phương án nằm chung 1 dòng
        List<Integer> starts = new ArrayList<>();
        Matcher m = OPTION_LABEL.matcher(raw);
        while (m.find()) {
            int s = m.start();
            if (s == 0 || Character.isWhitespace(raw.charAt(s - 1))) starts.add(s);
        }
        if (starts.isEmpty() || starts.get(0) != 0) starts.add(0, 0);
        for (int i = 0; i < starts.size(); i++) {
            int s = starts.get(i);
            int e = i + 1 < starts.size() ? starts.get(i + 1) : raw.length();
            String seg = raw.substring(s, e).replace('\t', ' ').trim();
            if (seg.isEmpty()) continue;
            Line line = new Line(seg.replaceAll("\\s{2,}", " "));
            line.option = true;
            int nonSpace = 0, markedCount = 0, boldCount = 0;
            for (int k = s; k < e && k < marks.size(); k++) {
                if (Character.isWhitespace(raw.charAt(k))) continue;
                nonSpace++;
                if (marks.get(k)) markedCount++;
                if (bolds.get(k)) boldCount++;
            }
            line.marked = markedCount > 0;
            line.bold = nonSpace > 0 && boldCount * 2 >= nonSpace;
            out.add(line);
        }
    }

    /**
     * Trong mỗi nhóm phương án của một câu:
     *  - nếu TẤT CẢ phương án đều được đánh dấu (vd. cả câu tô màu) thì coi như không đánh dấu;
     *  - nếu không có đánh dấu nào mà đúng 1 phương án in đậm thì đó là đáp án đúng.
     */
    private void applyBoldFallback(List<Line> lines) {
        int i = 0;
        while (i < lines.size()) {
            if (!lines.get(i).option) { i++; continue; }
            int j = i;
            while (j < lines.size() && lines.get(j).option) j++;
            List<Line> group = lines.subList(i, j);
            long marked = group.stream().filter(l -> l.marked).count();
            if (marked == group.size() && group.size() > 1) {
                group.forEach(l -> l.marked = false);
                marked = 0;
            }
            if (marked == 0) {
                List<Line> bold = group.stream().filter(l -> l.bold).toList();
                if (bold.size() == 1 && group.size() > 1) bold.get(0).marked = true;
            }
            i = j;
        }
    }

    private boolean isMarked(XWPFRun run) {
        UnderlinePatterns u = run.getUnderline();
        if (u != null && u != UnderlinePatterns.NONE) return true;
        if (run.isHighlighted()) return true;
        String color = run.getColor();
        if (color != null && color.length() == 6 && !"auto".equalsIgnoreCase(color)) {
            try {
                int r = Integer.parseInt(color.substring(0, 2), 16);
                int g = Integer.parseInt(color.substring(2, 4), 16);
                int b = Integer.parseInt(color.substring(4, 6), 16);
                int max = Math.max(r, Math.max(g, b));
                int min = Math.min(r, Math.min(g, b));
                // có màu rõ rệt (không phải đen / xám)
                return max >= 0x80 && (max - min) >= 0x50;
            } catch (NumberFormatException ignored) {
                return false;
            }
        }
        return false;
    }

    private static List<Boolean> repeat(boolean v, int n) {
        List<Boolean> l = new ArrayList<>(n);
        for (int i = 0; i < n; i++) l.add(v);
        return l;
    }

    // ------------------------------------------------------------------ file mẫu

    /** Tạo file Word mẫu để giáo viên tải về và soạn đề theo đúng định dạng. */
    public byte[] buildTemplate() throws IOException {
        try (XWPFDocument doc = new XWPFDocument(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            XWPFParagraph title = doc.createParagraph();
            title.setAlignment(ParagraphAlignment.CENTER);
            XWPFRun tr = title.createRun();
            tr.setBold(true);
            tr.setFontSize(14);
            tr.setText("ĐỀ KIỂM TRA MẪU – NHẬP ĐỀ TỪ WORD");

            note(doc, "Hướng dẫn: mỗi câu bắt đầu bằng \"Câu 1:\", \"Câu 2:\"...; mỗi phương án bắt đầu bằng A. B. C. D.");
            note(doc, "Đánh dấu đáp án đúng bằng một trong các cách: GẠCH CHÂN, TÔ MÀU ĐỎ, TÔ NỀN, đặt dấu * phía trước, "
                    + "thêm dòng \"Đáp án: B\" hoặc lập BẢNG ĐÁP ÁN ở cuối đề. Câu không có phương án sẽ thành câu tự luận.");
            doc.createParagraph();

            // Câu 1: đáp án gạch chân
            plain(doc, "Câu 1: HTTP là viết tắt của cụm từ nào?");
            plain(doc, "A. HyperText Transfer Package");
            XWPFParagraph p = doc.createParagraph();
            XWPFRun r = p.createRun();
            r.setText("B. HyperText Transfer Protocol");
            r.setUnderline(UnderlinePatterns.SINGLE);
            plain(doc, "C. High Transfer Text Protocol");
            plain(doc, "D. Hyper Tool Transfer Protocol");
            plain(doc, "Giải thích: HTTP là giao thức truyền tải siêu văn bản.");

            // Câu 2: đáp án tô đỏ, 4 phương án trên 1 dòng
            plain(doc, "Câu 2: Ngôn ngữ nào chạy trên máy ảo JVM?");
            p = doc.createParagraph();
            p.createRun().setText("A. Python\t\t");
            XWPFRun red = p.createRun();
            red.setText("B. Java");
            red.setColor("FF0000");
            p.createRun().setText("\t\tC. C#\t\tD. PHP");

            // Câu 3: nhiều đáp án đúng bằng dòng "Đáp án"
            plain(doc, "Câu 3: Những từ khóa nào dùng để khai báo lớp/giao diện trong Java?");
            plain(doc, "A. class");
            plain(doc, "B. interface");
            plain(doc, "C. struct");
            plain(doc, "D. def");
            plain(doc, "Đáp án: A, B");

            // Câu 4: tự luận
            plain(doc, "Câu 4: Trình bày ngắn gọn khái niệm kế thừa trong lập trình hướng đối tượng.");

            // Câu 5-6: dùng bảng đáp án
            plain(doc, "Câu 5: 2 + 2 = ?");
            plain(doc, "A. 3        B. 4        C. 5        D. 22");
            plain(doc, "Câu 6: Thủ đô của Việt Nam là?");
            plain(doc, "A. Hà Nội        B. Huế        C. Đà Nẵng        D. TP. Hồ Chí Minh");
            doc.createParagraph();
            XWPFParagraph h = doc.createParagraph();
            XWPFRun hr = h.createRun();
            hr.setBold(true);
            hr.setText("BẢNG ĐÁP ÁN");
            plain(doc, "5.B   6.A");

            doc.write(out);
            return out.toByteArray();
        }
    }

    private static void plain(XWPFDocument doc, String text) {
        doc.createParagraph().createRun().setText(text);
    }

    private static void note(XWPFDocument doc, String text) {
        XWPFRun r = doc.createParagraph().createRun();
        r.setItalic(true);
        r.setFontSize(10);
        r.setText(text);
    }
}
