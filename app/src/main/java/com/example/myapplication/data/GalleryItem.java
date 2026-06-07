package com.example.myapplication.data;

public class GalleryItem {
    public final long id;
    public final String filePath;
    public final String styleName;
    public final long createdAt;

    public GalleryItem(long id, String filePath, String styleName, long createdAt) {
        this.id = id;
        this.filePath = filePath;
        this.styleName = styleName;
        this.createdAt = createdAt;
    }
}
