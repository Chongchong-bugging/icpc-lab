package cn.edu.scuec.icpc.lab.attendance;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;
import java.util.UUID;

public interface AttendanceRecordRepository extends JpaRepository<AttendanceRecord, UUID> {

    Optional<AttendanceRecord> findBySessionIdAndPersonId(UUID sessionId, UUID personId);
}