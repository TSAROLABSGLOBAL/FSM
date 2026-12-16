package com.wfm.integrated.integration.inventory.dto;

/** A single {name, value} characteristic on a UIM resource (e.g. stockLocation). */
public record ResourceCharacteristicDto(String name, String value) {}
