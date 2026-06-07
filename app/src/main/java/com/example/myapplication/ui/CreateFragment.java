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
import android.widget.ImageView;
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
import com.example.myapplication.ml.style.ArtStyle;
import com.example.myapplication.ml.BitmapUtils;
import com.example.myapplication.ml.style.StyleTransferEngine;
import com.google.android.material.button.MaterialButton;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class CreateFragment extends Fragment implements StyleAdapter.OnStyleSelectedListener {

    private ImageView previewImage;
    private TextView statusText;
    private ProgressBar progressBar;
    private MaterialButton pickButton;
    private MaterialButton pickSampleButton;
    private MaterialButton createButton;
    private MaterialButton saveToDeviceButton;

    private Uri selectedUri;
    private String selectedAssetPath;
    private Bitmap generatedBitmap;
    private StyleAdapter styleAdapter;
    private StyleTransferEngine engine;
    private GalleryRepository galleryRepository;
    private SessionManager sessionManager;
    private ExecutorService executor;
    private boolean engineReady;

    private final ActivityResultLauncher<String> pickImageLauncher =
            registerForActivityResult(new ActivityResultContracts.GetContent(), uri -> {
                if (uri != null) {
                    selectedUri = uri;
                    selectedAssetPath = null;
                    generatedBitmap = null;
                    previewImage.setImageURI(uri);
                    statusText.setText(R.string.image_selected);
                    createButton.setEnabled(true);
                    saveToDeviceButton.setEnabled(false);
                }
            });

    private final ActivityResultLauncher<String> writePermissionLauncher =
            registerForActivityResult(new ActivityResultContracts.RequestPermission(), granted -> {
                if (granted) {
                    saveGeneratedImage();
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
        return inflater.inflate(R.layout.fragment_create, container, false);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        previewImage = view.findViewById(R.id.previewImage);
        statusText = view.findViewById(R.id.statusText);
        progressBar = view.findViewById(R.id.progressBar);
        pickButton = view.findViewById(R.id.btnPickImage);
        pickSampleButton = view.findViewById(R.id.btnPickSampleImage);
        createButton = view.findViewById(R.id.btnCreateArt);
        saveToDeviceButton = view.findViewById(R.id.btnSaveToDevice);

        galleryRepository = new GalleryRepository(requireContext());
        sessionManager = new SessionManager(requireContext());
        executor = Executors.newSingleThreadExecutor();

        styleAdapter = new StyleAdapter(this);
        androidx.recyclerview.widget.RecyclerView styleList =
                view.findViewById(R.id.styleRecycler);
        styleList.setAdapter(styleAdapter);


        pickButton.setOnClickListener(v -> pickImageLauncher.launch("image/*"));
        pickSampleButton.setOnClickListener(v -> showSampleImagePicker());
        createButton.setOnClickListener(v -> runStyleTransfer());
        saveToDeviceButton.setOnClickListener(v -> requestSaveGeneratedImage());
        createButton.setEnabled(false);

        initEngine();
    }

    private void initEngine() {
        statusText.setText(R.string.loading_models);
        progressBar.setVisibility(View.VISIBLE);
        executor.execute(() -> {
            StyleTransferEngine localEngine = new StyleTransferEngine(requireContext());
            boolean ok = localEngine.initialize();
            requireActivity().runOnUiThread(() -> {
                progressBar.setVisibility(View.GONE);
                if (ok) {
                    engine = localEngine;
                    engineReady = true;
                    applySelectedStyle();
                    statusText.setText(R.string.ready_to_create);
                } else {
                    engineReady = false;
                    statusText.setText(R.string.error_models_missing);
                    createButton.setEnabled(false);
                }
            });
        });
    }

    @Override
    public void onStyleSelected(ArtStyle style, int position) {
        if (engineReady && engine != null) {
            applySelectedStyle();
        }
    }

    private void applySelectedStyle() {
        ArtStyle style = styleAdapter.getSelectedStyle();
        Bitmap styleBitmap = BitmapUtils.drawableToBitmap(requireContext(), style.previewDrawableId, 512);
        engine.setStyleImage(styleBitmap);
    }

    private void runStyleTransfer() {
        if (!engineReady || (selectedUri == null && selectedAssetPath == null)) {
            return;
        }
        ArtStyle selectedStyle = styleAdapter.getSelectedStyle();
        Bitmap styleBitmap = BitmapUtils.drawableToBitmap(
                requireContext(),
                selectedStyle.previewDrawableId,
                512
        );
        engine.setStyleImage(styleBitmap);

        createButton.setEnabled(false);
        pickButton.setEnabled(false);
        pickSampleButton.setEnabled(false);
        saveToDeviceButton.setEnabled(false);
        progressBar.setVisibility(View.VISIBLE);
        statusText.setText(R.string.processing);

        executor.execute(() -> {
            try {
                Bitmap content = selectedAssetPath != null
                        ? BitmapUtils.loadFromAsset(requireContext(), selectedAssetPath, 1600)
                        : BitmapUtils.loadFromUri(requireContext(), selectedUri, 1600);
                Bitmap result = engine.transfer(content);
                ArtStyle style = selectedStyle;
                galleryRepository.saveImage(
                        sessionManager.getUserId(),
                        result,
                        style.displayName
                );
                requireActivity().runOnUiThread(() -> {
                    generatedBitmap = result;
                    previewImage.setImageBitmap(result);
                    progressBar.setVisibility(View.GONE);
                    statusText.setText(R.string.create_success);
                    Toast.makeText(requireContext(), R.string.saved_to_gallery, Toast.LENGTH_SHORT).show();
                    createButton.setEnabled(true);
                    pickButton.setEnabled(true);
                    pickSampleButton.setEnabled(true);
                    saveToDeviceButton.setEnabled(true);
                });
            } catch (Exception e) {
                requireActivity().runOnUiThread(() -> {
                    progressBar.setVisibility(View.GONE);
                    statusText.setText(getString(R.string.create_failed, e.getMessage()));
                    createButton.setEnabled(true);
                    pickButton.setEnabled(true);
                    pickSampleButton.setEnabled(true);
                    saveToDeviceButton.setEnabled(generatedBitmap != null);
                });
            }
        });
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
        generatedBitmap = null;
        try {
            Bitmap sample = BitmapUtils.loadFromAsset(requireContext(), assetPath, 1600);
            previewImage.setImageBitmap(sample);
            statusText.setText(R.string.image_selected);
            createButton.setEnabled(engineReady);
            saveToDeviceButton.setEnabled(false);
        } catch (IOException e) {
            Toast.makeText(requireContext(), e.getMessage(), Toast.LENGTH_SHORT).show();
        }
    }

    private void requestSaveGeneratedImage() {
        if (generatedBitmap == null) {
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
        saveGeneratedImage();
    }

    private void saveGeneratedImage() {
        Bitmap bitmap = generatedBitmap;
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
        if (engine != null) {
            engine.close();
        }
        if (executor != null) {
            executor.shutdownNow();
        }
        super.onDestroyView();
    }
}
