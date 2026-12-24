package com.krikbuzz.match;
/** Moderation boundary for the Phase 6 classifier. Implementations return true to block. */
public interface ModerationPolicy { boolean blocked(String text); }
