package com.traveldna.backend.model;

public record ActivityPredecessor(ActivityMapPoint previous, boolean ambiguous) {}
