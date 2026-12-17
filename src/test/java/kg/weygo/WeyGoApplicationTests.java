package kg.weygo;

import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import javax.imageio.ImageIO;
import kg.weygo.config.AdminInitializer;
import kg.weygo.entity.Role;
import kg.weygo.repository.DriverProfileRepository;
import kg.weygo.repository.UserRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(properties = {"spring.datasource.url=jdbc:h2:mem:tests;MODE=MSSQLServer",
        "spring.datasource.username=sa", "spring.datasource.password=", "weygo.admin-password=test-only"})
@AutoConfigureMockMvc
class WeyGoApplicationTests {
    @Autowired MockMvc mvc;
    @Autowired UserRepository users;
    @Autowired DriverProfileRepository profiles;
    @Autowired AdminInitializer initializer;
    @TempDir static Path uploads;

    @DynamicPropertySource
    static void testPaths(DynamicPropertyRegistry registry) {
        registry.add("weygo.uploads", () -> uploads.toString());
    }

    @Test
    void publicAppResources() throws Exception {
        mvc.perform(get("/")).andExpect(content().string(containsString("/manifest.webmanifest")));
        for (String path : new String[]{"/sw.js", "/pwa.js", "/offline.html", "/manifest.webmanifest",
                "/images/icon-180.png", "/images/icon-192.png", "/images/icon-512.png"}) {
            mvc.perform(get(path)).andExpect(status().isOk());
        }
        mvc.perform(get("/manifest.webmanifest")).andExpect(jsonPath("$.display").value("standalone"));
        mvc.perform(get("/api/session")).andExpect(status().isForbidden());
    }

    @Test
    void publicPagesAndCsrf() throws Exception {
        mvc.perform(get("/")).andExpect(content().string(containsString("/images/weygo.svg")));
        mvc.perform(get("/images/weygo.svg")).andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith("image/svg+xml"))
                .andExpect(content().string(containsString("<title id=\"brand\">WeyGo</title>")));
        for (String url : new String[]{"/", "/login/client", "/login/driver", "/register/client", "/register/driver"}) {
            mvc.perform(get(url)).andExpect(status().isOk())
                    .andExpect(content().string(not(containsString("/admin"))));
        }
        mvc.perform(post("/register/client")).andExpect(status().isForbidden());
        mvc.perform(post("/admin")).andExpect(status().isForbidden());
        mvc.perform(get("/driver/home")).andExpect(redirectedUrlPattern("**/login/driver"));
        mvc.perform(get("/client/home")).andExpect(redirectedUrlPattern("**/login/client"));
    }

    @Test
    void clientRegistrationAndRoleIsolation() throws Exception {
        mvc.perform(post("/register/client").with(csrf()).param("fullName", "Анна Тест")
                        .param("phone", "+996 700 123 456").param("role", "ADMIN").param("password", "pass1234"))
                .andExpect(redirectedUrl("/login/client?registered"));
        var account = users.findByLogin("996700123456").orElseThrow();
        assertThat(account.getRole()).isEqualTo(Role.CLIENT);
        assertThat(account.getPasswordHash()).isNotEqualTo("pass1234");
        mvc.perform(post("/register/client").with(csrf()).param("fullName", "Дубликат")
                        .param("phone", "996700123456").param("password", "other123"))
                .andExpect(view().name("register")).andExpect(model().hasErrors());
        mvc.perform(login("/login/driver", "996700123456", "pass1234"))
                .andExpect(redirectedUrl("/login/driver?error"));
        var session = enter("/login/client", "+996700123456", "pass1234", "/client/home");
        mvc.perform(get("/client/home").session(session))
                .andExpect(content().string(containsString("Анна Тест")));
        mvc.perform(get("/admin/dashboard").session(session)).andExpect(status().isForbidden());
        mvc.perform(get("/driver/home").session(session)).andExpect(status().isForbidden());
        mvc.perform(post("/logout").with(csrf()).session(session)).andExpect(redirectedUrl("/"));
        assertThat(session.isInvalid()).isTrue();
    }

    @Test
    void driverPhotosAndRollback() throws Exception {
        var bytes = new ByteArrayOutputStream();
        ImageIO.write(new BufferedImage(4, 4, BufferedImage.TYPE_INT_RGB), "png", bytes);
        byte[] png = bytes.toByteArray();
        mvc.perform(driver(png, new byte[]{1, 2})).andExpect(model().hasErrors());
        assertThat(users.existsByLogin("996555123456")).isFalse();
        assertThat(uploads).isEmptyDirectory();
        mvc.perform(driver(png, png)).andExpect(redirectedUrl("/login/driver?registered"));
        var profile = profiles.findAll().get(0);
        assertThat(profile.getPlate()).isEqualTo("01TEST");
        assertThat(profile.getPassportNumber()).isEqualTo("TEST001");
        for (String file : new String[]{profile.getDriverPhoto(), profile.getDocumentPhoto(), profile.getCarPhoto()}) {
            assertThat(uploads.resolve(file)).isRegularFile();
            mvc.perform(get("/uploads/" + file)).andExpect(status().isForbidden());
        }
        try (var files = Files.list(uploads)) {
            assertThat(files.count()).isEqualTo(3);
        }
        var session = enter("/login/driver", "996555123456", "password1", "/driver/home");
        mvc.perform(get("/driver/home").session(session)).andExpect(content().string(containsString("Водитель")));
        mvc.perform(get("/client/home").session(session)).andExpect(status().isForbidden());
    }

    private MockHttpServletRequestBuilder driver(byte[] first, byte[] last) {
        return multipart("/register/driver")
                .file(new MockMultipartFile("driverPhoto", "a.png", "image/png", first))
                .file(new MockMultipartFile("documentPhoto", "b.png", "image/png", first))
                .file(new MockMultipartFile("carPhoto", "c.png", "image/png", last))
                .param("fullName", "Тест Водитель").param("phone", "996555123456").param("password", "password1")
                .param("passportNumber", "TEST001").param("issuedBy", "Тест").param("issuedOn", "2024-06-02")
                .param("brand", "Test").param("model", "A").param("color", "Белый").param("plate", "01TEST")
                .with(csrf());
    }

    @Test
    void adminMustReauthenticate() throws Exception {
        var hash = users.findByLogin("admin").orElseThrow().getPasswordHash();
        initializer.run(null);
        assertThat(users.findByLogin("admin").orElseThrow().getPasswordHash()).isEqualTo(hash);
        mvc.perform(login("/login/client", "admin", "test-only")).andExpect(redirectedUrl("/login/client?error"));
        var session = enter("/admin", "admin", "test-only", "/admin/dashboard");
        mvc.perform(get("/admin/dashboard").session(session)).andExpect(status().isOk());
        mvc.perform(get("/admin").session(session)).andExpect(redirectedUrl("/admin"));
        assertThat(session.isInvalid()).isTrue();
        mvc.perform(get("/admin")).andExpect(view().name("login"));
        mvc.perform(get("/admin/dashboard")).andExpect(redirectedUrlPattern("**/admin"));
    }

    private MockHttpServletRequestBuilder login(String url, String username, String password) {
        return post(url).param("username", username).param("password", password).with(csrf());
    }

    private MockHttpSession enter(String url, String username, String password, String home) throws Exception {
        return (MockHttpSession) mvc.perform(login(url, username, password)).andExpect(redirectedUrl(home))
                .andReturn().getRequest().getSession(false);
    }
}
