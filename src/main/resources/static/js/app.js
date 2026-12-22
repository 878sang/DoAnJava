/* ==========================================================================
   LearnX Application Script — Layout, Theme, Dropdowns, Preview & AI Chat
   ========================================================================== */

let toastTimer = null;

function initThemeAndLayout() {
    const collapsed = localStorage.getItem('docuvault_sidebar_collapsed') === 'true';
    if (collapsed && window.innerWidth >= 1024) {
        document.body.classList.add('sidebar-collapsed');
    }

    document.addEventListener('click', (e) => {
        if (!e.target.closest('[data-dropdown-container]')) {
            closeAllDropdowns();
        }
    });

    document.addEventListener('keydown', (e) => {
        if (e.key === 'Escape') {
            closeAllDropdowns();
            closeMobileSidebar();
            document.querySelectorAll('[data-modal]').forEach(m => {
                if (m.dataset.locked === 'true') return;
                m.classList.add('hidden');
            });
        }
    });

    document.querySelectorAll('.flash-alert').forEach((el) => {
        setTimeout(() => {
            el.style.transition = 'opacity 0.25s ease';
            el.style.opacity = '0';
            setTimeout(() => el.remove(), 250);
        }, 6000);
    });
}

function toggleTheme() {
    const isDark = document.documentElement.classList.toggle('dark');
    localStorage.setItem('docuvault_theme', isDark ? 'dark' : 'light');
    if (window.lucide) lucide.createIcons();
    showToast(isDark ? 'Đã bật giao diện tối' : 'Đã bật giao diện sáng', 'info');
}

function toggleDesktopSidebar() {
    const collapsed = document.body.classList.toggle('sidebar-collapsed');
    localStorage.setItem('docuvault_sidebar_collapsed', collapsed ? 'true' : 'false');
}

function openMobileSidebar() {
    const sidebar = document.getElementById('app-sidebar');
    const backdrop = document.getElementById('mobile-sidebar-backdrop');
    if (!sidebar || !backdrop) return;
    sidebar.classList.remove('-translate-x-full');
    backdrop.classList.remove('hidden');
}

function closeMobileSidebar() {
    const sidebar = document.getElementById('app-sidebar');
    const backdrop = document.getElementById('mobile-sidebar-backdrop');
    if (!sidebar || !backdrop) return;
    sidebar.classList.add('-translate-x-full');
    backdrop.classList.add('hidden');
}

function toggleDropdown(id) {
    const target = document.getElementById(id);
    if (!target) return;
    const willOpen = target.classList.contains('hidden');
    closeAllDropdowns();
    if (willOpen) target.classList.remove('hidden');
}

function closeAllDropdowns() {
    ['notif-dropdown', 'user-dropdown'].forEach((id) => {
        const el = document.getElementById(id);
        if (el) el.classList.add('hidden');
    });
}

function markAllNotificationsRead() {
    fetch('/api/notifications/read-all', { method: 'POST' })
        .then(() => {
            document.querySelectorAll('#notif-list .notif-unread').forEach((item) => {
                item.classList.remove('bg-zinc-50', 'dark:bg-zinc-800/70', 'notif-unread');
            });
            const dot = document.getElementById('notif-dot');
            if (dot) dot.classList.add('hidden');
            showToast('Đã đánh dấu tất cả là đã đọc', 'success');
        })
        .catch(() => {});
}

function openModal(id) {
    const el = document.getElementById(id);
    if (el) {
        el.classList.remove('hidden');
        if (window.lucide) lucide.createIcons();
    }
}

let activePreviewDoc = { id: null, title: '', url: '' };
let previewAiHistory = [];
let lessonAiHistory = [];

function closeModal(id) {
    const el = document.getElementById(id);
    if (el) {
        el.classList.add('hidden');
        if (id === 'file-preview-modal') {
            const frame = document.getElementById('file-preview-frame');
            if (frame) frame.src = 'about:blank';
            const img = document.getElementById('file-preview-image');
            if (img) img.src = '';
            const docx = document.getElementById('file-preview-docx');
            if (docx) docx.innerHTML = '';
        }
    }
}

function togglePreviewAiPane() {
    const pane = document.getElementById('file-preview-ai-pane');
    if (pane) pane.classList.toggle('hidden');
}

function loadMammothIfNeeded() {
    return new Promise((resolve) => {
        if (window.mammoth) { resolve(true); return; }
        const script = document.createElement('script');
        script.src = 'https://cdn.jsdelivr.net/npm/mammoth@1.8.0/mammoth.browser.min.js';
        script.onload = () => resolve(true);
        script.onerror = () => resolve(false);
        document.head.appendChild(script);
    });
}

function openFilePreview(title, url, docId) {
    const titleEl = document.getElementById('file-preview-title');
    const subEl = document.getElementById('preview-ai-subtitle');
    const extEl = document.getElementById('file-preview-ext');
    const dlEl = document.getElementById('file-preview-download');
    const fbDlEl = document.getElementById('file-preview-fallback-dl');
    const frameEl = document.getElementById('file-preview-frame');
    const imgWrap = document.getElementById('file-preview-image-wrap');
    const imgEl = document.getElementById('file-preview-image');
    const docxWrap = document.getElementById('file-preview-docx-wrap');
    const docxEl = document.getElementById('file-preview-docx');
    const fallbackEl = document.getElementById('file-preview-fallback');

    if (!frameEl) {
        window.open(url, '_blank');
        return;
    }

    const safeTitle = title || 'Tài liệu';
    const parsedDocId = docId && /^\d+$/.test(String(docId)) ? Number(docId) : null;
    activePreviewDoc = { id: parsedDocId, title: safeTitle, url: url || '' };

    if (titleEl) titleEl.textContent = safeTitle;
    if (subEl) subEl.textContent = safeTitle;
    if (dlEl) dlEl.href = url;
    if (fbDlEl) fbDlEl.href = url;

    const cleanUrl = (url || '').split('?')[0].toLowerCase();
    const ext = cleanUrl.includes('.') ? cleanUrl.split('.').pop() : 'file';
    if (extEl) extEl.textContent = ext.toUpperCase();

    // Ẩn toàn bộ view trước khi bật đúng định dạng
    frameEl.classList.add('hidden');
    frameEl.src = 'about:blank';
    if (imgWrap) imgWrap.classList.add('hidden');
    if (docxWrap) docxWrap.classList.add('hidden');
    if (fallbackEl) fallbackEl.classList.add('hidden');

    if (ext === 'pdf') {
        frameEl.src = url + '#view=FitH';
        frameEl.classList.remove('hidden');
    } else if (['jpg', 'jpeg', 'png', 'gif', 'webp', 'svg'].includes(ext)) {
        if (imgEl && imgWrap) {
            imgEl.src = url;
            imgWrap.classList.remove('hidden');
        }
    } else if (ext === 'docx') {
        if (docxEl && docxWrap) {
            docxWrap.classList.remove('hidden');
            docxEl.innerHTML = '<p class="text-center text-sm text-zinc-500 py-8">Đang tải bản xem trước tài liệu Word...</p>';
            loadMammothIfNeeded().then(async (ok) => {
                if (!ok || !window.mammoth) {
                    docxEl.innerHTML = '<p class="text-center text-sm text-rose-500 py-8">Không tải được trình xem Word. Vui lòng bấm Tải về.</p>';
                    return;
                }
                try {
                    const resp = await fetch(url, { credentials: 'same-origin' });
                    if (!resp.ok) throw new Error('HTTP ' + resp.status);
                    const buf = await resp.arrayBuffer();
                    const res = await window.mammoth.convertToHtml({ arrayBuffer: buf });
                    docxEl.innerHTML = res.value || '<p class="text-center text-sm text-zinc-500 py-8">Tệp Word đang trống.</p>';
                } catch (err) {
                    docxWrap.classList.add('hidden');
                    if (fallbackEl) fallbackEl.classList.remove('hidden');
                }
            });
        }
    } else if (fallbackEl) {
        fallbackEl.classList.remove('hidden');
    }

    resetPreviewAiChat();
    openModal('file-preview-modal');
}

function resetPreviewAiChat() {
    previewAiHistory = [];
    const box = document.getElementById('preview-ai-messages');
    if (!box) return;
    const safeTitle = (activePreviewDoc.title || 'tài liệu này')
        .replace(/&/g, '&amp;').replace(/</g, '&lt;').replace(/>/g, '&gt;');
    box.innerHTML = `
        <div class="message bot-message">
            <div class="bot-avatar flex items-center justify-center"><i data-lucide="bot" class="w-4 h-4"></i></div>
            <div class="message-text text-xs leading-relaxed">
                Chào bạn! Mình thấy bạn đang mở tài liệu <strong>${safeTitle}</strong>. Hãy chọn gợi ý nhanh bên dưới hoặc đặt câu hỏi nhé!
            </div>
        </div>`;
    if (window.lucide) lucide.createIcons();
}

function sendQuickPreviewAiPrompt(text) {
    const input = document.getElementById('preview-ai-input');
    if (!input) return;
    input.value = text;
    sendPreviewAiMessage({ preventDefault: () => {} });
}

function renderAiMarkdown(raw) {
    let text = String(raw || '').replace(/\r\n/g, '\n');

    // 1. Bảo vệ các khối công thức LaTeX trước khi parse Markdown
    const mathBlocks = [];
    const protectMath = (match) => {
        const idx = mathBlocks.length;
        mathBlocks.push(match);
        return `@@MATH_${idx}@@`;
    };
    text = text.replace(/\$\$[\s\S]*?\$\$/g, protectMath);
    text = text.replace(/\\\[[\s\S]*?\\\]/g, protectMath);
    text = text.replace(/\\\([\s\S]*?\\\)/g, protectMath);
    text = text.replace(/\$(?!\s)(?:\\.|[^$\n])+?(?<!\s)\$/g, protectMath);

    // 2. Bảo vệ fenced code blocks
    const codeBlocks = [];
    text = text.replace(/```[\w-]*\n([\s\S]*?)```/g, (_, code) => {
        const idx = codeBlocks.length;
        const escaped = code.replace(/&/g, '&amp;').replace(/</g, '&lt;').replace(/>/g, '&gt;');
        codeBlocks.push(`<pre><code>${escaped}</code></pre>`);
        return `@@CODE_${idx}@@`;
    });

    // 3. Escape HTML an toàn
    text = text.replace(/&/g, '&amp;').replace(/</g, '&lt;').replace(/>/g, '&gt;');

    const formatInline = (line) => line
        .replace(/`([^`]+)`/g, '<code>$1</code>')
        .replace(/\*\*([^*]+)\*\*/g, '<strong>$1</strong>')
        .replace(/(?<!\*)\*([^*\n]+)\*(?!\*)/g, '<em>$1</em>');

    // 4. Chuyển từng dòng sang HTML (tiêu đề, danh sách, đoạn văn)
    const lines = text.split('\n');
    const out = [];
    let listTag = null;
    const closeList = () => {
        if (listTag) { out.push(`</${listTag}>`); listTag = null; }
    };

    for (const rawLine of lines) {
        const line = rawLine.trim();
        if (!line) { closeList(); continue; }
        if (/^@@CODE_\d+@@$/.test(line) || /^@@MATH_\d+@@$/.test(line)) {
            closeList();
            out.push(line);
            continue;
        }
        const hMatch = line.match(/^#{1,4}\s+(.+)$/);
        if (hMatch) {
            closeList();
            out.push(`<h4>${formatInline(hMatch[1])}</h4>`);
            continue;
        }
        const ulMatch = line.match(/^[-*•]\s+(.+)$/);
        if (ulMatch) {
            if (listTag !== 'ul') { closeList(); out.push('<ul>'); listTag = 'ul'; }
            out.push(`<li>${formatInline(ulMatch[1])}</li>`);
            continue;
        }
        const olMatch = line.match(/^\d+[.)]\s+(.+)$/);
        if (olMatch) {
            if (listTag !== 'ol') { closeList(); out.push('<ol>'); listTag = 'ol'; }
            out.push(`<li>${formatInline(olMatch[1])}</li>`);
            continue;
        }
        closeList();
        out.push(`<p>${formatInline(line)}</p>`);
    }
    closeList();

    let html = out.join('');
    // 5. Khôi phục code blocks & LaTeX
    html = html.replace(/@@CODE_(\d+)@@/g, (_, i) => codeBlocks[Number(i)] || '');
    html = html.replace(/@@MATH_(\d+)@@/g, (_, i) => mathBlocks[Number(i)] || '');
    return html;
}

function sendPreviewAiMessage(e) {
    if (e && typeof e.preventDefault === 'function') e.preventDefault();
    const input = document.getElementById('preview-ai-input');
    const box = document.getElementById('preview-ai-messages');
    const btn = document.getElementById('preview-ai-send');
    if (!input || !box) return;

    const rawMsg = input.value.trim();
    if (!rawMsg) return;

    const userRow = document.createElement('div');
    userRow.className = 'message user-message justify-end';
    const userBubble = document.createElement('div');
    userBubble.className = 'message-text text-xs';
    userBubble.textContent = rawMsg;
    userRow.appendChild(userBubble);
    box.appendChild(userRow);
    input.value = '';
    box.scrollTop = box.scrollHeight;

    const botRow = document.createElement('div');
    botRow.className = 'message bot-message';
    botRow.innerHTML = `
        <div class="bot-avatar flex items-center justify-center"><i data-lucide="bot" class="w-4 h-4"></i></div>
        <div class="message-text text-xs"><span class="ai-typing-dots"><span></span><span></span><span></span></span></div>`;
    box.appendChild(botRow);
    if (window.lucide) lucide.createIcons();
    box.scrollTop = box.scrollHeight;

    const botTextEl = botRow.querySelector('.message-text');
    if (btn) btn.disabled = true;

    fetch('/api/ai/chat', {
        method: 'POST',
        credentials: 'same-origin',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({
            message: rawMsg,
            documentId: activePreviewDoc.id,
            documentTitle: activePreviewDoc.title,
            history: previewAiHistory.slice(-8)
        })
    })
        .then(async r => {
            const data = await r.json().catch(() => ({}));
            if (!r.ok) throw new Error(data.error || ('Lỗi máy chủ (' + r.status + ')'));
            return data;
        })
        .then(data => {
            const reply = data.response || 'Không có phản hồi lúc này.';
            previewAiHistory.push({ role: 'user', text: rawMsg });
            previewAiHistory.push({ role: 'model', text: reply });
            botTextEl.classList.add('ai-md');
            botTextEl.innerHTML = renderAiMarkdown(reply);
            if (window.renderMath) window.renderMath(botTextEl);
            box.scrollTop = box.scrollHeight;
        })
        .catch(err => {
            botTextEl.className = 'message-text text-xs bg-rose-50 dark:bg-rose-950/50 text-rose-700 dark:text-rose-300';
            botTextEl.textContent = err.message || 'Lỗi kết nối tới trợ lý AI.';
        })
        .finally(() => {
            if (btn) btn.disabled = false;
        });
}

// ==================== AI CHATBOT (DoAnChuyenNghanh Style) ====================

function toggleAiChat() {
    const root = document.getElementById('ai-chatbot-root');
    if (!root) return;
    const isOpen = root.classList.toggle('show-chatbot');
    if (isOpen) {
        const input = document.getElementById('ai-chat-input');
        if (input) setTimeout(() => input.focus(), 120);
    }
}

function resetAiChat() {
    lessonAiHistory = [];
    const box = document.getElementById('ai-chat-messages');
    if (!box) return;
    box.innerHTML = `
        <div class="message bot-message">
            <div class="bot-avatar flex items-center justify-center"><i data-lucide="bot" class="w-4 h-4"></i></div>
            <div class="message-text">Cuộc trò chuyện đã được làm mới. Bạn muốn hỏi gì về bài giảng này?</div>
        </div>`;
    if (window.lucide) lucide.createIcons();
}

function sendQuickAiPrompt(text) {
    const input = document.getElementById('ai-chat-input');
    if (!input) return;
    input.value = text;
    sendAiMessage({ preventDefault: () => {} });
}

function sendAiMessage(e) {
    if (e && typeof e.preventDefault === 'function') e.preventDefault();
    const input = document.getElementById('ai-chat-input');
    const box = document.getElementById('ai-chat-messages');
    const btn = document.getElementById('ai-chat-send');
    if (!input || !box) return;

    const rawMsg = input.value.trim();
    if (!rawMsg) return;

    // Gắn mốc thời gian video nếu đang bật
    const includeTs = document.getElementById('ai-include-ts')?.checked;
    let displayMsg = rawMsg;
    let apiMsg = rawMsg;
    let videoTimestamp = null;
    let frameBase64 = null;
    if (includeTs && typeof learnxPlayerState !== 'undefined' && typeof formatClock === 'function') {
        const sec = Math.floor(learnxPlayerState.getCurrentTime() || 0);
        if (sec > 0) {
            videoTimestamp = sec;
            const label = formatClock(sec);
            displayMsg = `⏱ ${label} — ${rawMsg}`;
            apiMsg = `[Đang xem tại mốc video ${label}] ${rawMsg}`;
        }
    }
    // Chụp khung hình hiện tại nếu là video HTML5 tải lên để AI nhìn trực tiếp nội dung trên bảng/màn hình
    const html5Video = document.getElementById('lesson-html5-video') || document.getElementById('html5-player') || document.querySelector('#lesson-video-wrap video');
    if (html5Video && html5Video.readyState >= 2 && html5Video.videoWidth > 0) {
        try {
            const maxW = 768;
            const scale = html5Video.videoWidth > maxW ? maxW / html5Video.videoWidth : 1;
            const canvas = document.createElement('canvas');
            canvas.width = Math.round(html5Video.videoWidth * scale);
            canvas.height = Math.round(html5Video.videoHeight * scale);
            const ctx = canvas.getContext('2d');
            ctx.drawImage(html5Video, 0, 0, canvas.width, canvas.height);
            frameBase64 = canvas.toDataURL('image/jpeg', 0.68);
        } catch (err) {
            frameBase64 = null;
        }
    }

    const userRow = document.createElement('div');
    userRow.className = 'message user-message justify-end';
    const userBubble = document.createElement('div');
    userBubble.className = 'message-text';
    userBubble.textContent = displayMsg;
    userRow.appendChild(userBubble);
    box.appendChild(userRow);
    input.value = '';
    box.scrollTop = box.scrollHeight;

    const botRow = document.createElement('div');
    botRow.className = 'message bot-message';
    botRow.innerHTML = `
        <div class="bot-avatar flex items-center justify-center"><i data-lucide="bot" class="w-4 h-4"></i></div>
        <div class="message-text">
            <span class="ai-typing-dots"><span></span><span></span><span></span></span>
        </div>`;
    box.appendChild(botRow);
    if (window.lucide) lucide.createIcons();
    box.scrollTop = box.scrollHeight;

    const botTextEl = botRow.querySelector('.message-text');
    const ctxLessonEl = document.querySelector('[data-active-lesson-id]');
    const rawLessonId = ctxLessonEl ? ctxLessonEl.getAttribute('data-active-lesson-id') : '';
    const lessonId = rawLessonId && /^\d+$/.test(rawLessonId) ? Number(rawLessonId) : null;

    if (btn) btn.disabled = true;
    fetch('/api/ai/chat', {
        method: 'POST',
        credentials: 'same-origin',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({
            message: apiMsg,
            lessonId: lessonId,
            videoTimestamp: videoTimestamp,
            frameBase64: frameBase64,
            history: lessonAiHistory.slice(-8)
        })
    })
        .then(async r => {
            const data = await r.json().catch(() => ({}));
            if (!r.ok) {
                throw new Error(data.error || ('Máy chủ trả về lỗi (' + r.status + ')'));
            }
            return data;
        })
        .then(data => {
            const reply = data.response || 'Không có phản hồi lúc này.';
            lessonAiHistory.push({ role: 'user', text: apiMsg });
            lessonAiHistory.push({ role: 'model', text: reply });
            botTextEl.classList.add('ai-md');
            botTextEl.innerHTML = renderAiMarkdown(reply);
            if (window.renderMath) window.renderMath(botTextEl);
            box.scrollTop = box.scrollHeight;
        })
        .catch(err => {
            botTextEl.className = 'message-text bg-rose-50 dark:bg-rose-950/50 text-rose-700 dark:text-rose-300';
            botTextEl.textContent = err.message || 'Lỗi kết nối tới trợ lý AI.';
        })
        .finally(() => {
            if (btn) btn.disabled = false;
        });
}

function showToast(msg, variant = 'success') {
    const toast = document.getElementById('toast');
    const msgEl = document.getElementById('toast-msg');
    const iconEl = document.getElementById('toast-icon');
    if (!toast || !msgEl) return;

    const iconMap = {
        success: { icon: 'check',          color: 'text-emerald-400' },
        info:    { icon: 'info',           color: 'text-blue-400' },
        warning: { icon: 'alert-triangle', color: 'text-amber-400' },
        error:   { icon: 'alert-circle',   color: 'text-rose-400' }
    };
    const style = iconMap[variant] || iconMap.success;

    msgEl.textContent = msg;
    if (iconEl) {
        iconEl.setAttribute('data-lucide', style.icon);
        iconEl.className = `w-3.5 h-3.5 shrink-0 ${style.color}`;
    }

    toast.classList.remove('hidden');
    if (window.lucide) lucide.createIcons();

    clearTimeout(toastTimer);
    toastTimer = setTimeout(() => toast.classList.add('hidden'), 2600);
}

document.addEventListener('DOMContentLoaded', () => {
    initThemeAndLayout();
    if (window.lucide) lucide.createIcons();
});
