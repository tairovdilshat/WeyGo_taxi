package kg.weygo.repository;

import java.util.Collection;
import kg.weygo.entity.DriverAvailability;
import kg.weygo.entity.RideRequest;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface DriverAvailabilityRepository extends JpaRepository<DriverAvailability, Long> {
    @Query("""
            select count(a) from DriverAvailability a
            where a.available = true and a.driver.role = kg.weygo.entity.Role.DRIVER
              and not exists (select r.id from RideRequest r
                              where r.driver = a.driver and r.status in :active)
            """)
    long countFree(@Param("active") Collection<RideRequest.Status> active);
}
