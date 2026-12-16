package com.wfm.integrated.vision.quality;

/** The nine quality gates run against every uploaded validation photo. */
public enum ImageQualityCheckId {
    CORRUPTION("Image corruption"),
    RESOLUTION("Resolution check"),
    BLUR("Blur detection"),
    SHARPNESS("Sharpness"),
    BRIGHTNESS("Brightness"),
    CONTRAST("Contrast"),
    NOISE("Noise detection"),
    COLOR("Color validation"),
    EXPOSURE("Exposure check");

    private final String label;

    ImageQualityCheckId(String label) {
        this.label = label;
    }

    public String label() {
        return label;
    }

    /** Lower-camel id used in the JSON payload, e.g. {@code blur}, {@code resolution}. */
    public String id() {
        StringBuilder out = new StringBuilder(name().length());
        boolean upperNext = false;
        for (char c : name().toCharArray()) {
            if (c == '_') {
                upperNext = true;
            } else if (upperNext) {
                out.append(c);
                upperNext = false;
            } else {
                out.append(Character.toLowerCase(c));
            }
        }
        return out.toString();
    }
}
