package com.wfm.integrated.integration.inventory.dto;

/**
 * Query parameters accepted by the Inventory Stub resource search endpoints. Any {@code null} field
 * is omitted from the request. Not every endpoint honours every field (e.g. {@code logicalDevice}
 * ignores serialNumber/networkLocation), unsupported values are simply ignored server-side.
 *
 * <p>Build with {@link #builder()}.
 */
public record ResourceSearchQuery(
        String type,
        String partNumber,
        String serialNumber,
        String resourceStatus,
        String lifecycleState,
        String lifecycleSubState,
        String networkLocation,
        String stockLocation,
        String charPartNumber,
        String name,
        String q,
        String city,
        String faultStatus,
        String macId,
        String assetTag,
        String modelNumber,
        Integer limit,
        Integer offset) {

    public static Builder builder() {
        return new Builder();
    }

    /** Fluent builder because a search may set any subset of the (all-optional) filters. */
    public static final class Builder {
        private String type;
        private String partNumber;
        private String serialNumber;
        private String resourceStatus;
        private String lifecycleState;
        private String lifecycleSubState;
        private String networkLocation;
        private String stockLocation;
        private String charPartNumber;
        private String name;
        private String q;
        private String city;
        private String faultStatus;
        private String macId;
        private String assetTag;
        private String modelNumber;
        private Integer limit;
        private Integer offset;

        public Builder type(String type) {
            this.type = type;
            return this;
        }

        public Builder partNumber(String partNumber) {
            this.partNumber = partNumber;
            return this;
        }

        public Builder serialNumber(String serialNumber) {
            this.serialNumber = serialNumber;
            return this;
        }

        public Builder resourceStatus(String resourceStatus) {
            this.resourceStatus = resourceStatus;
            return this;
        }

        public Builder lifecycleState(String lifecycleState) {
            this.lifecycleState = lifecycleState;
            return this;
        }

        public Builder lifecycleSubState(String lifecycleSubState) {
            this.lifecycleSubState = lifecycleSubState;
            return this;
        }

        public Builder networkLocation(String networkLocation) {
            this.networkLocation = networkLocation;
            return this;
        }

        public Builder stockLocation(String stockLocation) {
            this.stockLocation = stockLocation;
            return this;
        }

        public Builder charPartNumber(String charPartNumber) {
            this.charPartNumber = charPartNumber;
            return this;
        }

        public Builder name(String name) {
            this.name = name;
            return this;
        }

        public Builder q(String q) {
            this.q = q;
            return this;
        }

        public Builder city(String city) {
            this.city = city;
            return this;
        }

        public Builder faultStatus(String faultStatus) {
            this.faultStatus = faultStatus;
            return this;
        }

        public Builder macId(String macId) {
            this.macId = macId;
            return this;
        }

        public Builder assetTag(String assetTag) {
            this.assetTag = assetTag;
            return this;
        }

        public Builder modelNumber(String modelNumber) {
            this.modelNumber = modelNumber;
            return this;
        }

        public Builder limit(Integer limit) {
            this.limit = limit;
            return this;
        }

        public Builder offset(Integer offset) {
            this.offset = offset;
            return this;
        }

        public ResourceSearchQuery build() {
            return new ResourceSearchQuery(
                    type,
                    partNumber,
                    serialNumber,
                    resourceStatus,
                    lifecycleState,
                    lifecycleSubState,
                    networkLocation,
                    stockLocation,
                    charPartNumber,
                    name,
                    q,
                    city,
                    faultStatus,
                    macId,
                    assetTag,
                    modelNumber,
                    limit,
                    offset);
        }
    }
}
