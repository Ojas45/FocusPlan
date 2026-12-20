package com.focusplan.user;

import java.util.UUID;

/** Published inside the deleting transaction, just before the user row (and its cascades) go. */
public record AccountDeleting(UUID userId) {}
