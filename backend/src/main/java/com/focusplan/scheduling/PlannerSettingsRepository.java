package com.focusplan.scheduling;

import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface PlannerSettingsRepository extends JpaRepository<PlannerSettings, UUID> {}
