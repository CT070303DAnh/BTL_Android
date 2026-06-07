package com.example.myapplication.ui;

import android.app.AlertDialog;
import android.graphics.BitmapFactory;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.recyclerview.widget.GridLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.example.myapplication.R;
import com.example.myapplication.data.GalleryItem;
import com.example.myapplication.data.GalleryRepository;
import com.example.myapplication.data.SessionManager;

import java.io.File;
import java.util.List;

public class GalleryFragment extends Fragment implements GalleryAdapter.OnGalleryActionListener {

    private GalleryRepository galleryRepository;
    private SessionManager sessionManager;
    private GalleryAdapter adapter;
    private TextView emptyText;

    @Nullable
    @Override
    public View onCreateView(
            @NonNull LayoutInflater inflater,
            @Nullable ViewGroup container,
            @Nullable Bundle savedInstanceState
    ) {
        return inflater.inflate(R.layout.fragment_gallery, container, false);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        galleryRepository = new GalleryRepository(requireContext());
        sessionManager = new SessionManager(requireContext());
        emptyText = view.findViewById(R.id.emptyGalleryText);
        RecyclerView recyclerView = view.findViewById(R.id.galleryRecycler);
        recyclerView.setLayoutManager(new GridLayoutManager(requireContext(), 2));
        adapter = new GalleryAdapter(this);
        recyclerView.setAdapter(adapter);
    }

    @Override
    public void onResume() {
        super.onResume();
        reloadGallery();
    }

    private void reloadGallery() {
        List<GalleryItem> items = galleryRepository.getItemsForUser(sessionManager.getUserId());
        adapter.submitList(items);
        emptyText.setVisibility(items.isEmpty() ? View.VISIBLE : View.GONE);
    }

    @Override
    public void onItemClick(GalleryItem item) {
        View dialogView = LayoutInflater.from(requireContext())
                .inflate(R.layout.dialog_image_preview, null);
        ImageView imageView = dialogView.findViewById(R.id.dialogImage);
        TextView meta = dialogView.findViewById(R.id.dialogMeta);
        imageView.setImageBitmap(BitmapFactory.decodeFile(item.filePath));
        meta.setText(item.styleName + "\n" + GalleryRepository.formatDate(item.createdAt));
        new AlertDialog.Builder(requireContext())
                .setTitle(R.string.gallery_preview_title)
                .setView(dialogView)
                .setPositiveButton(android.R.string.ok, null)
                .show();
    }

    @Override
    public void onItemLongClick(GalleryItem item) {
        new AlertDialog.Builder(requireContext())
                .setTitle(R.string.delete_image_title)
                .setMessage(R.string.delete_image_message)
                .setPositiveButton(R.string.delete, (d, w) -> {
                    boolean deleted = galleryRepository.deleteItem(
                            sessionManager.getUserId(),
                            item.id
                    );
                    if (deleted) {
                        Toast.makeText(requireContext(), R.string.deleted, Toast.LENGTH_SHORT).show();
                        reloadGallery();
                    }
                })
                .setNegativeButton(android.R.string.cancel, null)
                .show();
    }
}
