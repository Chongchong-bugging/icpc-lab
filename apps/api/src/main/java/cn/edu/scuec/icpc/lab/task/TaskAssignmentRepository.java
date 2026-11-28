package cn.edu.scuec.icpc.lab.task;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;
import java.util.UUID;

public interface TaskAssignmentRepository extends JpaRepository<TaskAssignment, UUID> {

    Optional<TaskAssignment> findByTaskIdAndAssigneeTypeAndAssigneeId(UUID taskId, String assigneeType, UUID assigneeId);
}