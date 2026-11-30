package com.skillproof.web;

import com.skillproof.config.RuleViolationException;
import com.skillproof.service.AccountService;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

/** Sign in and registration. */
@Controller
public class AuthController {

    private final AccountService accounts;

    public AuthController(AccountService accounts) {
        this.accounts = accounts;
    }

    @GetMapping("/login")
    public String login(@RequestParam(required = false) String error,
                        @RequestParam(required = false) String registered,
                        Model model) {
        model.addAttribute("failed", error != null);
        model.addAttribute("justRegistered", registered != null);
        model.addAttribute("minPasswordLength", AccountService.MIN_PASSWORD_LENGTH);
        return "auth/login";
    }

    @GetMapping("/register")
    public String registerForm(Model model) {
        model.addAttribute("minPasswordLength", AccountService.MIN_PASSWORD_LENGTH);
        return "auth/register";
    }

    /**
     * Creates a student account.
     *
     * <p>There is no role parameter, by design. The service always creates a
     * STUDENT, so no amount of adding fields to this form can produce a
     * verifier or an administrator.
     *
     * <p>On failure the submitted values are handed back as flash attributes so
     * the form can be refilled without the user retyping everything, and the
     * password is pointedly not among them.
     */
    @PostMapping("/register")
    public String register(@RequestParam String name,
                           @RequestParam String college,
                           @RequestParam String email,
                           @RequestParam String password,
                           @RequestParam(required = false) String confirmPassword,
                           RedirectAttributes flash) {
        try {
            if (confirmPassword != null && !password.equals(confirmPassword)) {
                throw new RuleViolationException("The two passwords do not match.");
            }
            accounts.register(name, college, email, password);
            return "redirect:/login?registered";
        } catch (RuleViolationException rejected) {
            flash.addFlashAttribute("error", rejected.getMessage());
            flash.addFlashAttribute("formName", name);
            flash.addFlashAttribute("formCollege", college);
            flash.addFlashAttribute("formEmail", email);
            return "redirect:/register";
        }
    }
}
