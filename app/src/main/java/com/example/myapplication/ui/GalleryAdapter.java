package com.example.myapplication.ui;

import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import com.bumptech.glide.Glide;
import com.example.myapplication.R;
import com.example.myapplication.data.GalleryItem;
import com.example.myapplication.data.GalleryRepository;

import java.io.File;
import java.util.ArrayList;
import java.util.List;

public class GalleryAdapter extends RecyclerView.Adapter<GalleryAdapter.GalleryViewHolder> {

    public interface OnGalleryActionListener {
        void onItemClick(GalleryItem item);

        void onFavoriteClick(GalleryItem item);

        void onDeleteClick(GalleryItem item);

        void onItemLongClick(GalleryItem item);
    }

    private final List<GalleryItem> items = new ArrayList<>();
    private final OnGalleryActionListener listener;

    public GalleryAdapter(OnGalleryActionListener listener) {
        this.listener = listener;
    }

    public void submitList(List<GalleryItem> newItems) {
        items.clear();
        items.addAll(newItems);
        notifyDataSetChanged();
    }

    @NonNull
    @Override
    public GalleryViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View view = LayoutInflater.from(parent.getContext())
                .inflate(R.layout.item_gallery, parent, false);
        return new GalleryViewHolder(view);
    }

    @Override
    public void onBindViewHolder(@NonNull GalleryViewHolder holder, int position) {
        GalleryItem item = items.get(position);
        Glide.with(holder.image.getContext())
                .load(new File(item.filePath))
                .centerCrop()
                .into(holder.image);
        holder.meta.setText(item.styleName + " - " + GalleryRepository.formatDate(item.createdAt));
        holder.favorite.setText(item.favorite ? "★" : "☆");
        holder.itemView.setOnClickListener(v -> listener.onItemClick(item));
        holder.favorite.setOnClickListener(v -> listener.onFavoriteClick(item));
        holder.delete.setOnClickListener(v -> listener.onDeleteClick(item));
        holder.itemView.setOnLongClickListener(v -> {
            listener.onItemLongClick(item);
            return true;
        });
    }

    @Override
    public int getItemCount() {
        return items.size();
    }

    static class GalleryViewHolder extends RecyclerView.ViewHolder {
        final ImageView image;
        final TextView meta;
        final TextView favorite;
        final TextView delete;

        GalleryViewHolder(@NonNull View itemView) {
            super(itemView);
            image = itemView.findViewById(R.id.galleryImage);
            meta = itemView.findViewById(R.id.galleryMeta);
            favorite = itemView.findViewById(R.id.galleryFavorite);
            delete = itemView.findViewById(R.id.galleryDelete);
        }
    }
}
