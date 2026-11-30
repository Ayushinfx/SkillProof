package com.skillproof.web;

import com.skillproof.config.NotFoundException;
import com.skillproof.config.RuleViolationException;
import jakarta.servlet.http.HttpServletRequest;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.multipart.MaxUploadSizeExceededException;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.net.URI;
import java.net.URISyntaxException;
import java.util.Set;

/**
 * Turns the exceptions the application raises on purpose into something a
 * person can act on.
 *
 * <p>A broken rule is an ordinary outcome of using the site, not a fault, so it
 * comes back as a message on the page the user was already on. A denied action
 * and a missing record get their own pages. Anything genuinely unexpected is
 * logged with its stack trace and shown as a generic failure, because an error
 * screen is not the place to describe the internals of the system.
 */
@ControllerAdvice
public class GlobalErrorAdvice {

    private static final Logger log = LoggerFactory.getLogger(GlobalErrorAdvice.class);

    /**
     * Paths a rule violation is allowed to bounce back to. Anything else falls
     * through to the dashboard, so a crafted Referer header cannot be used to
     * send somebody off the site with a message attached.
     */
    private static final Set<String> SAFE_PREFIXES = Set.of(
            "/dashboard", "/profile", "/skills", "/evidence", "/achievements",
            "/endorsements", "/verification", "/verify", "/discover",
            "/leaderboard", "/settings", "/admin", "/p/", "/register", "/login");

    @ExceptionHandler(RuleViolationException.class)
    public String onRuleViolation(RuleViolationException exception,
                                  HttpServletRequest request,
                                  RedirectAttributes flash) {
        flash.addFlashAttribute("error", exception.getMessage());
        return "redirect:" + safeReturnPath(request);
    }

    @ExceptionHandler(MaxUploadSizeExceededException.class)
    public String onOversizeUpload(HttpServletRequest request, RedirectAttributes flash) {
        flash.addFlashAttribute("error",
                "That file is too large. Upload a smaller document.");
        return "redirect:" + safeReturnPath(request);
    }

    @ExceptionHandler(AccessDeniedException.class)
    @ResponseStatus(HttpStatus.FORBIDDEN)
    public String onAccessDenied(AccessDeniedException exception, Model model) {
        model.addAttribute("reason", exception.getMessage());
        return "error/denied";
    }

    @ExceptionHandler(NotFoundException.class)
    @ResponseStatus(HttpStatus.NOT_FOUND)
    public String onNotFound(NotFoundException exception, Model model) {
        model.addAttribute("reason", exception.getMessage());
        return "error/not-found";
    }

    @ExceptionHandler(Exception.class)
    @ResponseStatus(HttpStatus.INTERNAL_SERVER_ERROR)
    public String onUnexpected(Exception exception, HttpServletRequest request, Model model) {
        log.error("Unhandled failure at {} {}",
                request.getMethod(), request.getRequestURI(), exception);
        model.addAttribute("reason",
                "Something went wrong at our end. The failure has been logged.");
        return "error/failure";
    }

    /**
     * Where to send the user back to. Only the path of the referring URL is
     * used, and only when it is one of ours, so this can never become an open
     * redirect.
     */
    private String safeReturnPath(HttpServletRequest request) {
        String referer = request.getHeader("Referer");
        if (referer == null || referer.isBlank()) {
            return "/dashboard";
        }
        try {
            URI uri = new URI(referer);
            String path = uri.getPath();
            if (path == null || path.isBlank()) {
                return "/dashboard";
            }
            boolean allowed = SAFE_PREFIXES.stream().anyMatch(path::startsWith);
            if (!allowed) {
                return "/dashboard";
            }
            return uri.getQuery() == null ? path : path + "?" + uri.getQuery();
        } catch (URISyntaxException malformed) {
            return "/dashboard";
        }
    }
}
