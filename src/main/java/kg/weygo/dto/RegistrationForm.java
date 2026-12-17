package kg.weygo.dto;

import jakarta.validation.constraints.*;
import java.nio.charset.StandardCharsets;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class RegistrationForm {
    @NotBlank(message = "Укажите ФИО")
    @Size(max = 120, message = "Максимум 120 символов")
    private String fullName;

    @NotBlank(message = "Укажите телефон")
    @Pattern(regexp = "[0-9]{7,15}", message = "Введите от 7 до 15 цифр")
    private String phone;

    @NotBlank(message = "Введите пароль")
    @Size(min = 8, message = "Минимум 8 символов")
    private String password;

    @AssertTrue(message = "Пароль слишком длинный (максимум 72 байта)")
    public boolean isPasswordLengthValid() {
        return password == null || password.getBytes(StandardCharsets.UTF_8).length <= 72;
    }

    public void setPhone(String value) {
        phone = normalizePhone(value);
    }

    public static String normalizePhone(String value) {
        return value == null ? "" : value.replaceAll("[\\s()\\-]", "").replaceFirst("^\\+(?=[0-9])", "");
    }
}

