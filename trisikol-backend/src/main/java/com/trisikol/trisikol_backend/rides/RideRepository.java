package com.trisikol.trisikol_backend.rides;
import java.util.*;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.domain.Pageable;

public interface RideRepository extends JpaRepository<Ride, Long> {
    Optional<Ride> findFirstByPassengerIdAndStatusOrderByIdDesc(Long passengerId, String status);
    @org.springframework.data.jpa.repository.Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    @org.springframework.data.jpa.repository.Query("select r from Ride r where r.id = ?1 and r.passengerId = ?2")
    Optional<Ride> lockPassengerRide(Long id, Long passengerId);
    Optional<Ride> findByQuoteId(String quoteId);
    List<Ride> findByStatusInOrderByIdAsc(Collection<String> statuses);
    List<Ride> findByPassengerIdOrderByIdDesc(Long id, Pageable page);
    List<Ride> findByDriverIdOrderByIdDesc(Long id, Pageable page);
}
