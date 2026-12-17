package kg.weygo.dto;

import jakarta.validation.constraints.*;
import java.time.LocalDate;
import lombok.Getter;
import lombok.Setter;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.multipart.MultipartFile;

@Getter
@Setter
public class DriverForm extends RegistrationForm {
    @NotBlank(message = "Укажите серию и номер паспорта")
    @Size(max = 32, message = "Максимум 32 символа")
    private String passportNumber;

    @NotBlank(message = "Укажите орган выдачи")
    @Size(max = 160, message = "Максимум 160 символов")
    private String issuedBy;

    @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
    @NotNull(message = "Укажите дату выдачи")
    @PastOrPresent(message = "Дата выдачи не может быть в будущем")
    private LocalDate issuedOn;

    private MultipartFile driverPhoto;
    private MultipartFile documentPhoto;
    private MultipartFile carPhoto;

    @NotBlank(message = "Заполните поле")
    @Size(max = 60, message = "Максимум 60 символов")
    private String brand;

    @NotBlank(message = "Заполните поле")
    @Size(max = 60, message = "Максимум 60 символов")
    private String model;

    @NotBlank(message = "Заполните поле")
    @Size(max = 60, message = "Максимум 60 символов")
    private String color;

    @NotBlank(message = "Заполните поле")
    @Size(max = 60, message = "Максимум 60 символов")
    private String plate;
}
