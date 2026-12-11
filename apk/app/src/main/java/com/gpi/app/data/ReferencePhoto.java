package com.gpi.app.data;

/**
 * A bundled reference photo and its attribution. Every photo shipped with GPI carries its author, licence
 * and source page; a photo of the crop shown for a variety that has none of its own is marked representative.
 */
public final class ReferencePhoto {
    /** ImageLoader source, e.g. {@code asset:img/crop/rice.jpg}. */
    public final String source;
    public final String title, author, license, licenseUrl, sourceUrl;
    /** True when this is the crop's photo standing in for a variety. */
    public final boolean representative;
    /** Crop name for the "Representative photo: …" label. */
    public final String cropName;

    ReferencePhoto(String source, String title, String author, String license, String licenseUrl, String sourceUrl,
                   boolean representative, String cropName) {
        this.source = source;
        this.title = title;
        this.author = author;
        this.license = license;
        this.licenseUrl = licenseUrl;
        this.sourceUrl = sourceUrl;
        this.representative = representative;
        this.cropName = cropName;
    }

    ReferencePhoto asRepresentative(String crop) {
        return new ReferencePhoto(source, title, author, license, licenseUrl, sourceUrl, true, crop);
    }

    /** One-line credit, e.g. "Photo: J. Smith · CC BY-SA 4.0". */
    public String credit() {
        return "Photo: " + (author == null || author.isEmpty() ? "unknown author" : author) + " · " + license;
    }
}
