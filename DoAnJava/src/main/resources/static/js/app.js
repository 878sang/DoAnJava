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
            document.querySelectorAll('[data-modal]').forEach(m => m.classList.add('hidden'));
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

function closeModal(id) {
    const el = document.getElementById(id);
    if (el) {
        el.classList.add('hidden');
        if (id === 'file-preview-modal') {
            const frame = document.getElementById('file-preview-frame');
            if (frame) frame.src = 'about:blank';
        }
    }
}

function openFilePreview(title, url) {
    const titleEl = document.getElementById('file-preview-title');
    const frameEl = document.getElementById('file-preview-frame');
    const dlEl = document.getElementById('file-preview-download');
    if (!frameEl) {
        window.open(url, '_blank');
        return;
    }
    if (titleEl) titleEl.textContent = title || 'Xem trước tài liệu';
    if (dlEl) dlEl.href = url;
    frameEl.src = url;
    openModal('file-preview-modal');
}

// ==================== AI CHATBOT ====================

function toggleAiChat() {
    const panel = document.getElementById('ai-chat-panel');
    if (!panel) return;
    panel.classList.toggle('hidden');
    if (!panel.classList.contains('hidden')) {
        const input = document.getElementById('ai-chat-input');
        if (input) input.focus();
    }
}

function sendAiMessage(e) {
    e.preventDefault();
    const input = document.getElementById('ai-chat-input');
    const box = document.getElementById('ai-chat-messages');
    const btn = document.getElementById('ai-chat-send');
    if (!input || !box) return;

    const msg = input.value.trim();
    if (!msg) return;

    const userBubble = document.createElement('div');
    userBubble.className = 'p-2.5 rounded-lg bg-zinc-900 dark:bg-zinc-100 text-white dark:text-zinc-900 ml-8 leading-relaxed';
    userBubble.textContent = msg;
    box.appendChild(userBubble);
    input.value = '';
    box.scrollTop = box.scrollHeight;

    const loadingBubble = document.createElement('div');
    loadingBubble.className = 'p-2.5 rounded-lg bg-zinc-100 dark:bg-zinc-800/80 text-zinc-500 mr-8';
    loadingBubble.textContent = 'Đang suy nghĩ...';
    box.appendChild(loadingBubble);
    box.scrollTop = box.scrollHeight;

    const ctxLessonEl = document.querySelector('[data-active-lesson-id]');
    const lessonId = ctxLessonEl ? ctxLessonEl.getAttribute('data-active-lesson-id') : null;

    if (btn) btn.disabled = true;
    fetch('/api/ai/chat', {
        method: 'POST',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({ message: msg, lessonId: lessonId })
    })
        .then(r => r.json())
        .then(data => {
            loadingBubble.className = 'p-2.5 rounded-lg bg-zinc-100 dark:bg-zinc-800/80 text-zinc-800 dark:text-zinc-200 mr-4 whitespace-pre-line leading-relaxed';
            loadingBubble.textContent = data.response || 'Không thể lấy phản hồi lúc này.';
            box.scrollTop = box.scrollHeight;
        })
        .catch(() => {
            loadingBubble.textContent = 'Lỗi kết nối tới trợ lý AI.';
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
