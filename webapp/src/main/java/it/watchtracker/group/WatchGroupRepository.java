package it.watchtracker.group;

import org.springframework.data.jpa.repository.JpaRepository;

/** RegistroGruppi del RAD: insieme dei gruppi di visione. */
public interface WatchGroupRepository extends JpaRepository<WatchGroup, Long> {}
