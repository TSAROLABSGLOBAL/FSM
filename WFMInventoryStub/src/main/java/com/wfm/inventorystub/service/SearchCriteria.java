package com.wfm.inventorystub.service;

/**
 * Search filters accepted across the UIM search endpoints. Blank/null filters are ignored, so an
 * empty criteria matches everything. Build with {@link #builder()}.
 */
public record SearchCriteria(
        String type,
        String partNumber,
        String serialNumber,
        String resourceStatus,
        String lifecycleState,
        String lifecycleSubState,
        String networkLocation,
        String stockLocation,
        String name,
        String q,
        String city,
        String macId,
        String assetTag,
        String manufacturer,
        String modelNumber,
        String category,
        String equipmentType,
        String faultStatus,
        String place,
        String customerId,
        String serviceId,
        /** Restrict to in-service devices (resourceStatus=Installed or lifecycleState=INSTALLED). */
        boolean installedOnly,
        int limit,
        int offset) {

    public static Builder builder() {
        return new Builder();
    }

    /** Mutable builder — keeps the growing filter list readable at the call sites. */
    public static final class Builder {

        private String type;
        private String partNumber;
        private String serialNumber;
        private String resourceStatus;
        private String lifecycleState;
        private String lifecycleSubState;
        private String networkLocation;
        private String stockLocation;
        private String name;
        private String q;
        private String city;
        private String macId;
        private String assetTag;
        private String manufacturer;
        private String modelNumber;
        private String category;
        private String equipmentType;
        private String faultStatus;
        private String place;
        private String customerId;
        private String serviceId;
        private boolean installedOnly;
        private int limit = 200;
        private int offset;

        public Builder type(String v) {
            this.type = v;
            return this;
        }

        public Builder partNumber(String v) {
            this.partNumber = v;
            return this;
        }

        public Builder serialNumber(String v) {
            this.serialNumber = v;
            return this;
        }

        public Builder resourceStatus(String v) {
            this.resourceStatus = v;
            return this;
        }

        public Builder lifecycleState(String v) {
            this.lifecycleState = v;
            return this;
        }

        public Builder lifecycleSubState(String v) {
            this.lifecycleSubState = v;
            return this;
        }

        public Builder networkLocation(String v) {
            this.networkLocation = v;
            return this;
        }

        public Builder stockLocation(String v) {
            this.stockLocation = v;
            return this;
        }

        public Builder name(String v) {
            this.name = v;
            return this;
        }

        public Builder q(String v) {
            this.q = v;
            return this;
        }

        public Builder city(String v) {
            this.city = v;
            return this;
        }

        public Builder macId(String v) {
            this.macId = v;
            return this;
        }

        public Builder assetTag(String v) {
            this.assetTag = v;
            return this;
        }

        public Builder manufacturer(String v) {
            this.manufacturer = v;
            return this;
        }

        public Builder modelNumber(String v) {
            this.modelNumber = v;
            return this;
        }

        public Builder category(String v) {
            this.category = v;
            return this;
        }

        public Builder equipmentType(String v) {
            this.equipmentType = v;
            return this;
        }

        public Builder faultStatus(String v) {
            this.faultStatus = v;
            return this;
        }

        public Builder place(String v) {
            this.place = v;
            return this;
        }

        public Builder customerId(String v) {
            this.customerId = v;
            return this;
        }

        public Builder serviceId(String v) {
            this.serviceId = v;
            return this;
        }

        public Builder installedOnly(boolean v) {
            this.installedOnly = v;
            return this;
        }

        public Builder limit(int v) {
            this.limit = v;
            return this;
        }

        public Builder offset(int v) {
            this.offset = v;
            return this;
        }

        public SearchCriteria build() {
            return new SearchCriteria(type, partNumber, serialNumber, resourceStatus, lifecycleState,
                    lifecycleSubState, networkLocation, stockLocation, name, q, city, macId, assetTag,
                    manufacturer, modelNumber, category, equipmentType, faultStatus, place, customerId,
                    serviceId, installedOnly, limit, offset);
        }
    }
}
