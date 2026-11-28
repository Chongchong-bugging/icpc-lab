package cn.edu.scuec.icpc.lab.task;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface TaskProblemRepository extends JpaRepository<TaskProblem, UUID> {

    List<TaskProblem> findByTaskId(UUID taskId);

    boolean existsByTaskIdAndProblemId(UUID taskId, UUID problemId);
}