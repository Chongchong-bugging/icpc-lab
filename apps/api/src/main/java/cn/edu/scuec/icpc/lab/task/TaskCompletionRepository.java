package cn.edu.scuec.icpc.lab.task;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface TaskCompletionRepository extends JpaRepository<TaskCompletion, UUID> {

    List<TaskCompletion> findByAssignmentIdOrderByCreatedAtAsc(UUID assignmentId);

    Optional<TaskCompletion> findByAssignmentIdAndProblemId(UUID assignmentId, UUID problemId);
}