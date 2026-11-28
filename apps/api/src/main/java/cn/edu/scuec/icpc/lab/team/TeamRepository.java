package cn.edu.scuec.icpc.lab.team;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface TeamRepository extends JpaRepository<Team, UUID> {

    Optional<Team> findBySeasonTermIdAndName(UUID seasonTermId, String name);

    List<Team> findAllByOrderByCreatedAtDesc();
}