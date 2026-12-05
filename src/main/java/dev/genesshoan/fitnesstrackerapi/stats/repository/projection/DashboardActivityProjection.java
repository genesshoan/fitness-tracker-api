package dev.genesshoan.fitnesstrackerapi.stats.repository.projection;

import java.time.LocalDate;

public record DashboardActivityProjection(LocalDate date, long workouts) {}
