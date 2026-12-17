package kg.weygo.repository;

import kg.weygo.entity.DriverProfile;
import org.springframework.data.jpa.repository.JpaRepository;

public interface DriverProfileRepository extends JpaRepository<DriverProfile, Long> {
    java.util.Optional<DriverProfile> findByUserId(Long userId);
}
