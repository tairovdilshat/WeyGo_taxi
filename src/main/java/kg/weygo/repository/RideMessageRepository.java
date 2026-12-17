package kg.weygo.repository;

import java.util.List;
import kg.weygo.entity.RideMessage;
import org.springframework.data.jpa.repository.JpaRepository;

public interface RideMessageRepository extends JpaRepository<RideMessage, Long> {
    List<RideMessage> findTop50ByRideIdOrderByIdDesc(Long rideId);
}
