package cn.edu.scuec.icpc.lab.team;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface TeamMemberRepository extends JpaRepository<TeamMember, UUID> {

    List<TeamMember> findByTeamIdAndLeftAtIsNull(UUID teamId);

    List<TeamMember> findByPersonIdAndLeftAtIsNull(UUID personId);

    Optional<TeamMember> findByTeamIdAndPersonIdAndLeftAtIsNull(UUID teamId, UUID personId);

    long countByTeamIdAndLeftAtIsNull(UUID teamId);
}