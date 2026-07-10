package com.example.myapplication.ui;

import android.Manifest;
import android.app.AlertDialog;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.os.Build;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.fragment.app.Fragment;
import androidx.recyclerview.widget.GridLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.example.myapplication.R;
import com.example.myapplication.data.GalleryItem;
import com.example.myapplication.data.GalleryRepository;
import com.example.myapplication.data.SessionManager;
import com.example.myapplication.ml.BitmapUtils;
import com.google.android.material.button.MaterialButtonToggleGroup;

import java.util.List;

public class GalleryFragment extends Fragment implements GalleryAdapter.OnGalleryActionListener {

    private GalleryRepository galleryRepository;
    private SessionManager sessionManager;
    private GalleryAdapter adapter;
    private TextView emptyText;
    private GalleryItem pendingSaveItem;
    private boolean favoritesOnly;

    private final ActivityResultLauncher<String> writePermissionLauncher =
            registerForActivityResult(new ActivityResultContracts.RequestPermission(), granted -> {
                if (granted) {
                    saveGalleryItemToDevice(pendingSaveItem);
                } else {
                    Toast.makeText(
                            requireContext(),
                            R.string.storage_permission_denied,
                            Toast.LENGTH_SHORT
                    ).show();
                }
                pendingSaveItem = null;
            });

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
        MaterialButtonToggleGroup filterGroup = view.findViewById(R.id.galleryFilterGroup);
        RecyclerView recyclerView = view.findViewById(R.id.galleryRecycler);
        recyclerView.setLayoutManager(new GridLayoutManager(requireContext(), 2));
        adapter = new GalleryAdapter(this);
        recyclerView.setAdapter(adapter);
        filterGroup.addOnButtonCheckedListener((group, checkedId, isChecked) -> {
            if (!isChecked) {
                return;
            }
            favoritesOnly = checkedId == R.id.btnGalleryFavorites;
            reloadGallery();
        });
    }

    @Override
    public void onResume() {
        super.onResume();
        reloadGallery();
    }

    private void reloadGallery() {
        List<GalleryItem> items = galleryRepository.getItemsForUser(sessionManager.getUserId(), favoritesOnly);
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
        meta.setText(buildHistoryText(item));
        new AlertDialog.Builder(requireContext())
                .setTitle(R.string.gallery_preview_title)
                .setView(dialogView)
                .setNeutralButton(R.string.save_to_device, (dialog, which) -> requestSaveGalleryItem(item))
                .setNegativeButton(R.string.share_image, (dialog, which) -> shareGalleryItem(item))
                .setPositiveButton(android.R.string.ok, null)
                .show();
    }

    @Override
    public void onFavoriteClick(GalleryItem item) {
        boolean updated = galleryRepository.setFavorite(
                sessionManager.getUserId(),
                item.id,
                !item.favorite
        );
        if (updated) {
            Toast.makeText(
                    requireContext(),
                    item.favorite ? R.string.favorite_removed : R.string.favorite_added,
                    Toast.LENGTH_SHORT
            ).show();
            reloadGallery();
        }
    }

    @Override
    public void onDeleteClick(GalleryItem item) {
        confirmDeleteItem(item);
    }

    private void requestSaveGalleryItem(GalleryItem item) {
        if (Build.VERSION.SDK_INT <= Build.VERSION_CODES.P
                && ContextCompat.checkSelfPermission(
                        requireContext(),
                        Manifest.permission.WRITE_EXTERNAL_STORAGE
                ) != PackageManager.PERMISSION_GRANTED) {
            pendingSaveItem = item;
            writePermissionLauncher.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE);
            return;
        }
        saveGalleryItemToDevice(item);
    }

    private void saveGalleryItemToDevice(GalleryItem item) {
        if (item == null) {
            return;
        }

        Bitmap bitmap = BitmapFactory.decodeFile(item.filePath);
        if (bitmap == null) {
            Toast.makeText(requireContext(), R.string.gallery_save_failed, Toast.LENGTH_SHORT).show();
            return;
        }

        try {
            BitmapUtils.saveToDeviceGallery(requireContext(), bitmap);
            Toast.makeText(requireContext(), R.string.saved_to_device, Toast.LENGTH_SHORT).show();
        } catch (Exception e) {
            Toast.makeText(
                    requireContext(),
                    getString(R.string.save_to_device_failed, e.getMessage()),
                    Toast.LENGTH_SHORT
            ).show();
        } finally {
            bitmap.recycle();
        }
    }

    private void shareGalleryItem(GalleryItem item) {
        Bitmap bitmap = BitmapFactory.decodeFile(item.filePath);
        if (bitmap == null) {
            Toast.makeText(requireContext(), R.string.gallery_save_failed, Toast.LENGTH_SHORT).show();
            return;
        }
        try {
            Intent intent = BitmapUtils.createShareIntent(requireContext(), bitmap);
            Intent facebookIntent = new Intent(intent);
            if (isPackageInstalled("com.facebook.katana")) {
                facebookIntent.setPackage("com.facebook.katana");
                startActivity(facebookIntent);
                return;
            }
            if (isPackageInstalled("com.facebook.lite")) {
                facebookIntent.setPackage("com.facebook.lite");
                startActivity(facebookIntent);
                return;
            }
            startActivity(Intent.createChooser(intent, getString(R.string.share_image)));
        } catch (ActivityNotFoundException e) {
            Toast.makeText(requireContext(), R.string.share_app_missing, Toast.LENGTH_SHORT).show();
        } catch (Exception e) {
            Toast.makeText(requireContext(), getString(R.string.share_failed, e.getMessage()), Toast.LENGTH_SHORT).show();
        } finally {
            bitmap.recycle();
        }
    }

    private boolean isPackageInstalled(String packageName) {
        try {
            requireContext().getPackageManager().getPackageInfo(packageName, 0);
            return true;
        } catch (PackageManager.NameNotFoundException e) {
            return false;
        }
    }

    private String buildHistoryText(GalleryItem item) {
        return item.styleName
                + "\n" + GalleryRepository.formatDate(item.createdAt)
                + "\n" + getString(R.string.history_type_label, item.sourceType)
                + "\n" + getString(R.string.history_strength_label, item.styleStrength)
                + "\n" + getString(
                R.string.history_adjustments_label,
                item.brightness,
                item.contrast,
                item.saturation,
                item.sharpness
        )
                + "\n" + getString(item.favorite ? R.string.favorite_yes : R.string.favorite_no);
    }

    @Override
    public void onItemLongClick(GalleryItem item) {
        confirmDeleteItem(item);
    }

    private void confirmDeleteItem(GalleryItem item) {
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
