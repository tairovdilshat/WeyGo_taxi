package kg.weygo.controller;

import jakarta.validation.Valid;
import java.io.IOException;
import kg.weygo.dto.DriverForm;
import kg.weygo.dto.RegistrationForm;
import kg.weygo.service.RegistrationService;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MaxUploadSizeExceededException;

@Controller
@RequiredArgsConstructor
@RequestMapping("/register")
public class RegistrationController {
    private final RegistrationService service;

    @GetMapping("/client")
    public String client(Model model) {
        model.addAttribute("form", new RegistrationForm());
        model.addAttribute("driver", false);
        return "register";
    }

    @GetMapping("/driver")
    public String driver(Model model) {
        model.addAttribute("form", new DriverForm());
        model.addAttribute("driver", true);
        return "register";
    }

    @PostMapping("/client")
    public String client(@Valid @ModelAttribute("form") RegistrationForm form,
                         BindingResult errors, Model model) {
        return submit(form, errors, model);
    }

    @PostMapping("/driver")
    public String driver(@Valid @ModelAttribute("form") DriverForm form,
                         BindingResult errors, Model model) {
        return submit(form, errors, model);
    }

    private String submit(RegistrationForm form, BindingResult errors, Model model) {
        boolean driver = form instanceof DriverForm;
        model.addAttribute("driver", driver);
        if (!errors.hasErrors()) {
            try {
                service.register(form);
                return driver ? "redirect:/login/driver?registered" : "redirect:/login/client?registered";
            } catch (IllegalArgumentException e) {
                errors.reject("invalid", e.getMessage());
            } catch (DataIntegrityViolationException e) {
                errors.reject("duplicate", "Этот телефон уже зарегистрирован");
            } catch (IOException e) {
                errors.reject("upload", "Не удалось сохранить фотографии. Проверьте файлы и повторите попытку.");
            }
        }
        return "register";
    }

    @ControllerAdvice
    static class UploadErrors {
        @ExceptionHandler(MaxUploadSizeExceededException.class)
        public String oversized() {
            return "redirect:/register/driver?size";
        }
    }
}
