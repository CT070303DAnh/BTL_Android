package com.example.myapplication.ui;

import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import com.example.myapplication.R;
import com.example.myapplication.ml.style.ArtStyle;

import java.util.Arrays;
import java.util.List;

public class StyleAdapter extends RecyclerView.Adapter<StyleAdapter.StyleViewHolder> {

    public interface OnStyleSelectedListener {
        void onStyleSelected(ArtStyle style, int position);
    }

    private final List<ArtStyle> styles = Arrays.asList(ArtStyle.values());
    private int selectedPosition = 0;
    private final OnStyleSelectedListener listener;

    public StyleAdapter(OnStyleSelectedListener listener) {
        this.listener = listener;
    }

    public ArtStyle getSelectedStyle() {
        return styles.get(selectedPosition);
    }

    @NonNull
    @Override
    public StyleViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View view = LayoutInflater.from(parent.getContext())
                .inflate(R.layout.item_style, parent, false);
        return new StyleViewHolder(view);
    }

    @Override
    public void onBindViewHolder(@NonNull StyleViewHolder holder, int position) {
        ArtStyle style = styles.get(position);
        holder.name.setText(style.displayName);
        holder.preview.setImageResource(style.previewDrawableId);
        holder.itemView.setSelected(position == selectedPosition);
        holder.itemView.setOnClickListener(v -> {
            int previous = selectedPosition;
            selectedPosition = holder.getBindingAdapterPosition();
            notifyItemChanged(previous);
            notifyItemChanged(selectedPosition);
            listener.onStyleSelected(style, selectedPosition);
        });
    }

    @Override
    public int getItemCount() {
        return styles.size();
    }

    static class StyleViewHolder extends RecyclerView.ViewHolder {
        final ImageView preview;
        final TextView name;

        StyleViewHolder(@NonNull View itemView) {
            super(itemView);
            preview = itemView.findViewById(R.id.stylePreview);
            name = itemView.findViewById(R.id.styleName);
        }
    }
}
