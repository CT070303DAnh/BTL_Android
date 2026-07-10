package com.example.myapplication.ui;

import android.Manifest;
import android.app.AlertDialog;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.fragment.app.Fragment;

import com.example.myapplication.R;
import com.example.myapplication.data.GalleryRepository;
import com.example.myapplication.data.SessionManager;
import com.example.myapplication.ml.BitmapUtils;
import com.example.myapplication.ml.restore.RemoteRestoreClient;
import com.example.myapplication.ml.restore.RestoreModel;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.button.MaterialButtonToggleGroup;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class RestoreFragment extends Fragment {

    private BeforeAfterImageView previewImage;
    private TextView statusText;
    private ProgressBar progressBar;
    private MaterialButton pickButton;
    private MaterialButton pickSampleButton;
    private MaterialButton restoreButton;
    private MaterialButton saveToDeviceButton;
    private MaterialButtonToggleGroup restoreModelGroup;

    private Uri selectedUri;
    private String selectedAssetPath;
    private Bitmap restoredBitmap;
    private RestoreModel selectedRestoreModel = RestoreModel.GFPGAN;
    private RemoteRestoreClient remoteRestoreClient;
    private GalleryRepository galleryRepository;
    private SessionManager sessionManager;
    private ExecutorService executor;
    private boolean remoteReady;

    private final ActivityResultLauncher<String> pickImageLauncher =
            registerForActivityResult(new ActivityResultContracts.GetContent(), uri -> {
                if (uri != null) {
                    selectedUri = uri;
                    selectedAssetPath = null;
                    restoredBitmap = null;
                    previewImage.clearComparison();
                    previewImage.setImageURI(uri);
                    statusText.setText(R.string.restore_image_selected);
                    restoreButton.setEnabled(remoteReady);
                    saveToDeviceButton.setEnabled(false);
                }
            });

    private final ActivityResultLauncher<String> writePermissionLauncher =
            registerForActivityResult(new ActivityResultContracts.RequestPermission(), granted -> {
                if (granted) {
                    saveRestoredImage();
                } else {
                    Toast.makeText(
                            requireContext(),
                            R.string.storage_permission_denied,
                            Toast.LENGTH_SHORT
                    ).show();
                }
            });

    @Nullable
    @Override
    public View onCreateView(
            @NonNull LayoutInflater inflater,
            @Nullable ViewGroup container,
            @Nullable Bundle savedInstanceState
    ) {
        return inflater.inflate(R.layout.fragment_restore, container, false);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        previewImage = view.findViewById(R.id.restorePreviewImage);
        statusText = view.findViewById(R.id.restoreStatusText);
        progressBar = view.findViewById(R.id.restoreProgressBar);
        pickButton = view.findViewById(R.id.btnRestorePickImage);
        pickSampleButton = view.findViewById(R.id.btnRestorePickSampleImage);
        restoreButton = view.findViewById(R.id.btnRestorePhoto);
        saveToDeviceButton = view.findViewById(R.id.btnRestoreSaveToDevice);
        restoreModelGroup = view.findViewById(R.id.restoreModelGroup);

        galleryRepository = new GalleryRepository(requireContext());
        sessionManager = new SessionManager(requireContext());
        remoteRestoreClient = new RemoteRestoreClient(requireContext());
        executor = Executors.newSingleThreadExecutor();

        pickButton.setOnClickListener(v -> pickImageLauncher.launch("image/*"));
        pickSampleButton.setOnClickListener(v -> showSampleImagePicker());
        restoreButton.setOnClickListener(v -> runPhotoRestore());
        saveToDeviceButton.setOnClickListener(v -> requestSaveRestoredImage());
        restoreModelGroup.addOnButtonCheckedListener((group, checkedId, isChecked) -> {
            if (isChecked) {
                selectedRestoreModel = restoreModelForButton(checkedId);
            }
        });
        remoteReady = true;
        restoreButton.setEnabled(false);
        statusText.setText(R.string.restore_ready);
    }

    private void runPhotoRestore() {
        if (!remoteReady || (selectedUri == null && selectedAssetPath == null)) {
            return;
        }

        restoreButton.setEnabled(false);
        pickButton.setEnabled(false);
        pickSampleButton.setEnabled(false);
        restoreModelGroup.setEnabled(false);
        saveToDeviceButton.setEnabled(false);
        progressBar.setVisibility(View.VISIBLE);
        statusText.setText(R.string.restore_processing);

        executor.execute(() -> {
            try {
                RestoreModel restoreModel = selectedRestoreModel;
                Bitmap source = selectedAssetPath != null
                        ? BitmapUtils.loadFromAsset(requireContext(), selectedAssetPath, 1600)
                        : BitmapUtils.loadFromUri(requireContext(), selectedUri, 1600);
                Bitmap result = remoteRestoreClient.restore(source, restoreModel);
                galleryRepository.saveImage(
                        sessionManager.getUserId(),
                        result,
                        restoreModel.displayName,
                        getString(R.string.history_type_restore),
                        0,
                        0,
                        0,
                        0,
                        0
                );
                requireActivity().runOnUiThread(() -> {
                    restoredBitmap = result;
                    previewImage.showComparison(source, result);
                    progressBar.setVisibility(View.GONE);
                    statusText.setText(R.string.restore_success);
                    Toast.makeText(requireContext(), R.string.saved_to_gallery, Toast.LENGTH_SHORT).show();
                    restoreButton.setEnabled(true);
                    pickButton.setEnabled(true);
                    pickSampleButton.setEnabled(true);
                    restoreModelGroup.setEnabled(true);
                    saveToDeviceButton.setEnabled(true);
                });
            } catch (Exception e) {
                requireActivity().runOnUiThread(() -> {
                    progressBar.setVisibility(View.GONE);
                    statusText.setText(getString(R.string.restore_failed, e.getMessage()));
                    restoreButton.setEnabled(true);
                    pickButton.setEnabled(true);
                    pickSampleButton.setEnabled(true);
                    restoreModelGroup.setEnabled(true);
                    saveToDeviceButton.setEnabled(restoredBitmap != null);
                });
            }
        });
    }

    private RestoreModel restoreModelForButton(int checkedId) {
        if (checkedId == R.id.btnRestoreModelOpenCv) {
            return RestoreModel.OPENCV;
        }
        if (checkedId == R.id.btnRestoreModelGfpgan) {
            return RestoreModel.GFPGAN;
        }
        return RestoreModel.GFPGAN;
    }

    private void showSampleImagePicker() {
        List<String> sampleImages = getSampleImages();
        if (sampleImages.isEmpty()) {
            Toast.makeText(requireContext(), R.string.sample_images_empty, Toast.LENGTH_SHORT).show();
            return;
        }
        String[] labels = new String[sampleImages.size()];
        for (int i = 0; i < sampleImages.size(); i++) {
            labels[i] = sampleImages.get(i).substring("sample_images/".length());
        }
        new AlertDialog.Builder(requireContext())
                .setTitle(R.string.sample_images_title)
                .setItems(labels, (dialog, which) -> selectSampleImage(sampleImages.get(which)))
                .show();
    }

    private List<String> getSampleImages() {
        List<String> images = new ArrayList<>();
        try {
            String[] files = requireContext().getAssets().list("sample_images");
            if (files == null) {
                return images;
            }
            for (String file : files) {
                if (BitmapUtils.isSupportedImageFile(file)) {
                    images.add("sample_images/" + file);
                }
            }
        } catch (IOException ignored) {
        }
        return images;
    }

    private void selectSampleImage(String assetPath) {
        selectedAssetPath = assetPath;
        selectedUri = null;
        restoredBitmap = null;
        previewImage.clearComparison();
        try {
            Bitmap sample = BitmapUtils.loadFromAsset(requireContext(), assetPath, 1600);
            previewImage.setImageBitmap(sample);
            statusText.setText(R.string.restore_image_selected);
            restoreButton.setEnabled(remoteReady);
            saveToDeviceButton.setEnabled(false);
        } catch (IOException e) {
            Toast.makeText(requireContext(), e.getMessage(), Toast.LENGTH_SHORT).show();
        }
    }

    private void requestSaveRestoredImage() {
        if (restoredBitmap == null) {
            return;
        }
        if (Build.VERSION.SDK_INT <= Build.VERSION_CODES.P
                && ContextCompat.checkSelfPermission(
                        requireContext(),
                        Manifest.permission.WRITE_EXTERNAL_STORAGE
                ) != PackageManager.PERMISSION_GRANTED) {
            writePermissionLauncher.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE);
            return;
        }
        saveRestoredImage();
    }

    private void saveRestoredImage() {
        Bitmap bitmap = restoredBitmap;
        if (bitmap == null) {
            return;
        }
        saveToDeviceButton.setEnabled(false);
        statusText.setText(R.string.saving_to_device);
        executor.execute(() -> {
            try {
                BitmapUtils.saveToDeviceGallery(requireContext(), bitmap);
                requireActivity().runOnUiThread(() -> {
                    statusText.setText(R.string.saved_to_device);
                    Toast.makeText(requireContext(), R.string.saved_to_device, Toast.LENGTH_SHORT).show();
                    saveToDeviceButton.setEnabled(true);
                });
            } catch (Exception e) {
                requireActivity().runOnUiThread(() -> {
                    statusText.setText(getString(R.string.save_to_device_failed, e.getMessage()));
                    saveToDeviceButton.setEnabled(true);
                });
            }
        });
    }

    @Override
    public void onDestroyView() {
        if (executor != null) {
            executor.shutdownNow();
        }
        super.onDestroyView();
    }
}
