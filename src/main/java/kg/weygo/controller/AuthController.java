package kg.weygo.controller;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import kg.weygo.entity.Role;
import kg.weygo.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.Authentication;
import org.springframework.security.web.authentication.logout.SecurityContextLogoutHandler;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;

@Controller
@RequiredArgsConstructor
public class AuthController {
    private final UserRepository users;

    @GetMapping("/api/session")
    @org.springframework.web.bind.annotation.ResponseBody
    public java.util.Map<String,Object> session(Authentication auth, org.springframework.security.web.csrf.CsrfToken csrf) {
        return java.util.Map.of("id", users.findByLogin(auth.getName()).orElseThrow().getId(), "token", csrf.getToken());
    }

    @GetMapping("/")
    public String index() {
        return "index";
    }

    @GetMapping("/login/client")
    public String client(Model model) {
        model.addAttribute("role", Role.CLIENT);
        return "login";
    }

    @GetMapping("/login/driver")
    public String driver(Model model) {
        model.addAttribute("role", Role.DRIVER);
        return "login";
    }

    @GetMapping("/admin")
    public String admin(Authentication auth, HttpServletRequest request,
                        HttpServletResponse response, Model model) {
        if (auth != null) {
            new SecurityContextLogoutHandler().logout(request, response, auth);
            return "redirect:/admin";
        }
        model.addAttribute("role", Role.ADMIN);
        return "login";
    }

    @GetMapping({"/client/home", "/driver/home", "/admin/dashboard", "/admin/map", "/admin/orders",
            "/admin/drivers", "/admin/passengers", "/admin/vehicles", "/admin/finance",
            "/admin/pricing", "/admin/traffic", "/admin/analytics", "/admin/settings"})
    public String home(Authentication auth, Model model) {
        var user = users.findByLogin(auth.getName()).orElseThrow();
        model.addAttribute("accountId", user.getId());
        model.addAttribute("fullName", user.getFullName());
        model.addAttribute("role", user.getRole());
        return "home";
    }
}
