package kg.weygo.repository;

import java.util.Collection;
import java.util.Optional;
import kg.weygo.entity.RideRequest;
import org.springframework.data.jpa.repository.JpaRepository;

public interface RideRequestRepository extends JpaRepository<RideRequest, Long> {
    java.util.List<RideRequest> findByStatusAndDriverIsNullAndPassengerIsNotNullOrderByIdAsc(RideRequest.Status status);
    Optional<RideRequest> findFirstByDriverIdAndStatusInOrderByIdDesc(Long driverId, Collection<RideRequest.Status> states);

    @org.springframework.data.jpa.repository.Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    Optional<RideRequest> findLockedById(Long id);
    Optional<RideRequest> findFirstByPassengerIdAndStatusInOrderByIdDesc(Long passengerId, Collection<RideRequest.Status> states);
    java.util.List<RideRequest> findByDriverIdAndStatusOrderByCompletedAtDescIdDesc(Long driver, RideRequest.Status status);
    java.util.List<RideRequest> findTop10ByPassengerIdAndStatusOrderByIdDesc(Long passenger, RideRequest.Status status);
    org.springframework.data.domain.Slice<RideRequest> findByPassengerIdAndStatusInOrderByIdDesc(
            Long passengerId, Collection<RideRequest.Status> statuses, org.springframework.data.domain.Pageable page);
    long countByStatusIn(Collection<RideRequest.Status> statuses);
    Optional<RideRequest> findByPassengerIdAndQuoteId(Long passengerId, String quoteId);
}
