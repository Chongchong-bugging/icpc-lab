package cn.edu.scuec.icpc.lab.attendance;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface AttendanceAmendmentRepository extends JpaRepository<AttendanceAmendment, UUID> {

    List<AttendanceAmendment> findByRecordIdOrderByAmendedAtAscCreatedAtAsc(UUID recordId);
}