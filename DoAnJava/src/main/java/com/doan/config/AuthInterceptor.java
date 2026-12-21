package com.doan.config;

import com.doan.entity.SiteSetting;
import com.doan.entity.User;
import com.doan.repository.AppNotificationRepository;
import com.doan.repository.NavMenuRepository;
import com.doan.repository.SiteSettingRepository;
import com.doan.repository.UserRepository;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.servlet.ModelAndView;

@Component
@RequiredArgsConstructor
public class AuthInterceptor implements HandlerInterceptor {

    public static final String SESSION_USER_ID = "LEARNX_USER_ID";

    private final UserRepository userRepository;
    private final AppNotificationRepository notificationRepository;
    private final SiteSettingRepository siteSettingRepository;
    private final NavMenuRepository navMenuRepository;

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) throws Exception {
        String uri = request.getRequestURI();

        if ("/admin/login".equals(uri)) {
            return true;
        }

        HttpSession session = request.getSession(false);
        User currentUser = null;
        if (session != null && session.getAttribute(SESSION_USER_ID) instanceof Long userId) {
            currentUser = userRepository.findById(userId).orElse(null);
            if (currentUser != null) {
                request.setAttribute("currentUserObj", currentUser);
            }
        }

        if (uri.startsWith("/student") || uri.startsWith("/teacher") || uri.startsWith("/admin")
                || uri.startsWith("/profile") || uri.startsWith("/contact")
                || uri.startsWith("/notifications") || uri.startsWith("/api/")) {
            if (currentUser == null) {
                if (uri.startsWith("/api/")) {
                    response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
                    return false;
                }
                String loginPath = uri.startsWith("/admin") ? "/admin/login" : "/login";
                response.sendRedirect(request.getContextPath() + loginPath);
                return false;
            }

            if (uri.startsWith("/admin") && currentUser.getRole() != User.Role.ADMIN) {
                response.sendRedirect(request.getContextPath() + homeFor(currentUser));
                return false;
            }
            if (uri.startsWith("/teacher") && currentUser.getRole() != User.Role.TEACHER && currentUser.getRole() != User.Role.ADMIN) {
                response.sendRedirect(request.getContextPath() + homeFor(currentUser));
                return false;
            }
            if (uri.startsWith("/student") && currentUser.getRole() != User.Role.STUDENT && currentUser.getRole() != User.Role.ADMIN && currentUser.getRole() != User.Role.TEACHER) {
                response.sendRedirect(request.getContextPath() + homeFor(currentUser));
                return false;
            }
        }

        return true;
    }

    @Override
    public void postHandle(HttpServletRequest request, HttpServletResponse response, Object handler, ModelAndView modelAndView) {
        if (modelAndView == null || modelAndView.getViewName() == null) return;
        if (modelAndView.getViewName().startsWith("redirect:")) return;

        String siteName = siteSettingRepository.findById("site_name").map(SiteSetting::getValue).orElse("LearnX");
        String primaryColor = siteSettingRepository.findById("primary_color").map(SiteSetting::getValue).orElse("#18181B");
        String logoUrl = siteSettingRepository.findById("logo_url").map(SiteSetting::getValue).orElse("");

        modelAndView.addObject("siteName", siteName);
        modelAndView.addObject("sitePrimaryColor", primaryColor);
        modelAndView.addObject("siteLogoUrl", logoUrl);
        modelAndView.addObject("currentUri", request.getRequestURI());

        if (request.getAttribute("currentUserObj") instanceof User user) {
            modelAndView.addObject("currentUser", user);
            modelAndView.addObject("notifications", notificationRepository.findTop10ByUserOrderByCreatedAtDesc(user));
            modelAndView.addObject("unreadCount", notificationRepository.countByUserAndReadFalse(user));
            if (user.getRole() == User.Role.STUDENT || user.getRole() == User.Role.TEACHER) {
                modelAndView.addObject("dynamicMenus", navMenuRepository.findByRoleAndActiveTrueOrderBySortOrderAsc(user.getRole()));
            }
        }
    }

    public static String homeFor(User user) {
        if (user == null) return "/login";
        return switch (user.getRole()) {
            case ADMIN -> "/admin/dashboard";
            case TEACHER -> "/teacher/dashboard";
            case STUDENT -> "/student/courses";
        };
    }
}
