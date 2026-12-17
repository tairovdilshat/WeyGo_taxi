package kg.weygo.service;

import java.io.IOException;
import kg.weygo.dto.DriverForm;
import kg.weygo.dto.RegistrationForm;
import kg.weygo.entity.DriverProfile;
import kg.weygo.entity.Role;
import kg.weygo.entity.User;
import kg.weygo.repository.DriverProfileRepository;
import kg.weygo.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class RegistrationService {
    private final UserRepository users;
    private final DriverProfileRepository profiles;
    private final PasswordEncoder encoder;
    private final PhotoStorage photos;

    @Transactional(rollbackFor = IOException.class)
    public void register(RegistrationForm form) throws IOException {
        if (users.existsByLogin(form.getPhone())) {
            throw new IllegalArgumentException("Этот телефон уже зарегистрирован");
        }
        Role role = form instanceof DriverForm ? Role.DRIVER : Role.CLIENT;
        User user = users.saveAndFlush(new User(form.getFullName().strip(), form.getPhone(),
                encoder.encode(form.getPassword()), role));

        if (form instanceof DriverForm driver) {
            user.setReviewStatus("PENDING");
            var profile = new DriverProfile();
            profile.setUser(user);
            profile.setPassportNumber(driver.getPassportNumber().strip());
            profile.setIssuedBy(driver.getIssuedBy().strip());
            profile.setIssuedOn(driver.getIssuedOn());
            profile.setDriverPhoto(photos.save(driver.getDriverPhoto(), "фото водителя"));
            profile.setDocumentPhoto(photos.save(driver.getDocumentPhoto(), "фото документа"));
            profile.setCarPhoto(photos.save(driver.getCarPhoto(), "фото автомобиля"));
            profile.setBrand(driver.getBrand().strip());
            profile.setModel(driver.getModel().strip());
            profile.setColor(driver.getColor().strip());
            profile.setPlate(driver.getPlate().strip());
            profiles.save(profile);
        }
    }
}
