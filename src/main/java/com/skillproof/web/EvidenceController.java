package com.skillproof.web;

import com.skillproof.domain.*;
import com.skillproof.service.*;
import org.springframework.core.io.Resource;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.time.LocalDate;

/** Filing evidence against a skill, and the controlled download of a stored file. */
@Controller
@RequestMapping("/evidence")
public class EvidenceController {

    private final AccountService accounts;
    private final EvidenceService evidence;
    private final SkillService skills;
    private final AchievementService achievements;
    private final StorageService storage;

    public EvidenceController(AccountService accounts,
                              EvidenceService evidence,
                              SkillService skills,
                              AchievementService achievements,
                              StorageService storage) {
        this.accounts = accounts;
        this.evidence = evidence;
        this.skills = skills;
        this.achievements = achievements;
        this.storage = storage;
    }

    @GetMapping
    public String list(Authentication auth, Model model) {
        Student student = accounts.requireStudent(auth);

        model.addAttribute("items", evidence.of(student));
        model.addAttribute("skills", skills.of(student));
        model.addAttribute("achievements", achievements.of(student));
        model.addAttribute("kinds", EvidenceKind.values());
        model.addAttribute("tiers", EvidenceTier.values());
        model.addAttribute("maxUpload", storage.config().readableMaxSize());
        model.addAttribute("allowedExtensions", storage.config().getAllowedExtensions());
        model.addAttribute("today", LocalDate.now());
        return "student/evidence";
    }

    @PostMapping
    public String add(Authentication auth,
                      @RequestParam Long skillId,
                      @RequestParam String title,
                      @RequestParam EvidenceKind kind,
                      @RequestParam(required = false) String description,
                      @RequestParam(required = false) String url,
                      @RequestParam(defaultValue = "1") Integer complexity,
                      @RequestParam(required = false)
                      @org.springframework.format.annotation.DateTimeFormat(iso =
                              org.springframework.format.annotation.DateTimeFormat.ISO.DATE)
                      LocalDate completedOn,
                      @RequestParam(required = false) Long achievementId,
                      @RequestParam(required = false) MultipartFile file,
                      RedirectAttributes flash) {

        Student student = accounts.requireStudent(auth);

        EvidenceService.Submission form = new EvidenceService.Submission(
                skillId, title, kind, description, url, complexity, completedOn, achievementId);
        evidence.add(student, form, file);

        flash.addFlashAttribute("success",
                "Evidence filed at the self-reported tier. A reviewer decides what it is worth.");
        return "redirect:/evidence";
    }

    @PostMapping("/{id}/delete")
    public String delete(Authentication auth,
                         @PathVariable Long id,
                         RedirectAttributes flash) {
        Student student = accounts.requireStudent(auth);
        evidence.remove(student, id);
        flash.addFlashAttribute("success", "Evidence removed.");
        return "redirect:/evidence";
    }

    /**
     * Serves a stored evidence document.
     *
     * <p>This is the only route to an uploaded file. Files live outside the
     * static resource roots, so there is no URL that reaches one without
     * passing the ownership and role check below. The response is sent as an
     * attachment with a fixed content type, which keeps a stored document from
     * being rendered as a page in the context of this site.
     */
    @GetMapping("/{id}/file")
    public ResponseEntity<Resource> download(Authentication auth, @PathVariable Long id) {
        Account viewer = accounts.require(auth);
        Evidence item = evidence.byId(id);

        if (!item.hasFile()) {
            throw new com.skillproof.config.NotFoundException("That evidence has no document.");
        }
        if (!evidence.mayDownload(viewer, item)) {
            throw new AccessDeniedException(
                    "Evidence documents are visible to the student who filed them and to reviewers.");
        }

        Resource resource = storage.load(item.getStoredFile());
        String filename = item.getOriginalFilename() == null
                ? "evidence"
                : item.getOriginalFilename();

        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        ContentDisposition.attachment().filename(filename).build().toString())
                .header(HttpHeaders.CONTENT_TYPE,
                        item.getContentType() == null
                                ? MediaType.APPLICATION_OCTET_STREAM_VALUE
                                : item.getContentType())
                .header(HttpHeaders.CACHE_CONTROL, "private, no-store")
                .header("X-Content-Type-Options", "nosniff")
                .body(resource);
    }
}
