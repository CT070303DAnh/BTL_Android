package com.example.myapplication.ui;

import android.Manifest;
import android.app.AlertDialog;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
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
import com.example.myapplication.ml.style.ArtStyle;
import com.example.myapplication.ml.BitmapUtils;
import com.example.myapplication.ml.style.StyleTransferEngine;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.slider.Slider;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class CreateFragment extends Fragment implements StyleAdapter.OnStyleSelectedListener {

    private BeforeAfterImageView previewImage;
    private TextView statusText;
    private TextView styleStrengthText;
    private TextView brightnessText;
    private TextView contrastText;
    private TextView saturationText;
    private TextView sharpnessText;
    private ProgressBar progressBar;
    private MaterialButton pickButton;
    private MaterialButton pickSampleButton;
    private MaterialButton pickCustomStyleButton;
    private MaterialButton pickPhoneStyleButton;
    private MaterialButton createButton;
    private MaterialButton applyAdjustmentsButton;
    private MaterialButton shareButton;
    private MaterialButton saveToDeviceButton;
    private Slider styleStrengthSlider;
    private Slider brightnessSlider;
    private Slider contrastSlider;
    private Slider saturationSlider;
    private Slider sharpnessSlider;

    private Uri selectedUri;
    private String selectedAssetPath;
    private Bitmap customStyleBitmap;
    private String customStyleName;
    private String selectedStyleName;
    private Bitmap generatedBaseBitmap;
    private Bitmap generatedBitmap;
    private Bitmap currentContentBitmap;
    private long currentGalleryItemId = -1;
    private StyleAdapter styleAdapter;
    private StyleTransferEngine engine;
    private GalleryRepository galleryRepository;
    private SessionManager sessionManager;
    private ExecutorService executor;
    private final Handler adjustmentHandler = new Handler(Looper.getMainLooper());
    private Runnable pendingAdjustmentPreview;
    private int adjustmentPreviewRequestId;
    private boolean engineReady;

    private final ActivityResultLauncher<String> pickImageLauncher =
            registerForActivityResult(new ActivityResultContracts.GetContent(), uri -> {
                if (uri != null) {
                    selectedUri = uri;
                    selectedAssetPath = null;
                    generatedBitmap = null;
                    generatedBaseBitmap = null;
                    currentGalleryItemId = -1;
                    previewImage.clearComparison();
                    previewImage.setImageURI(uri);
                    statusText.setText(R.string.image_selected);
                    createButton.setEnabled(engineReady);
                    saveToDeviceButton.setEnabled(false);
                    shareButton.setEnabled(false);
                    applyAdjustmentsButton.setEnabled(false);
                }
            });

    private final ActivityResultLauncher<String> pickStyleLauncher =
            registerForActivityResult(new ActivityResultContracts.GetContent(), uri -> {
                if (uri != null) {
                    try {
                        if (customStyleBitmap != null) {
                            customStyleBitmap.recycle();
                        }
                        customStyleBitmap = BitmapUtils.loadFromUri(requireContext(), uri, 512);
                        customStyleName = getString(R.string.custom_style_name);
                        selectedStyleName = customStyleName;
                        if (engineReady && engine != null) {
                            engine.setStyleImage(customStyleBitmap);
                        }
                        Toast.makeText(requireContext(), R.string.custom_style_selected, Toast.LENGTH_SHORT).show();
                    } catch (IOException e) {
                        Toast.makeText(requireContext(), e.getMessage(), Toast.LENGTH_SHORT).show();
                    }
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
        styleStrengthText = view.findViewById(R.id.styleStrengthText);
        brightnessText = view.findViewById(R.id.brightnessText);
        contrastText = view.findViewById(R.id.contrastText);
        saturationText = view.findViewById(R.id.saturationText);
        sharpnessText = view.findViewById(R.id.sharpnessText);
        progressBar = view.findViewById(R.id.progressBar);
        pickButton = view.findViewById(R.id.btnPickImage);
        pickSampleButton = view.findViewById(R.id.btnPickSampleImage);
        pickCustomStyleButton = view.findViewById(R.id.btnPickCustomStyle);
        pickPhoneStyleButton = view.findViewById(R.id.btnPickPhoneStyle);
        createButton = view.findViewById(R.id.btnCreateArt);
        applyAdjustmentsButton = view.findViewById(R.id.btnApplyAdjustments);
        shareButton = view.findViewById(R.id.btnShareImage);
        saveToDeviceButton = view.findViewById(R.id.btnSaveToDevice);
        styleStrengthSlider = view.findViewById(R.id.styleStrengthSlider);
        brightnessSlider = view.findViewById(R.id.brightnessSlider);
        contrastSlider = view.findViewById(R.id.contrastSlider);
        saturationSlider = view.findViewById(R.id.saturationSlider);
        sharpnessSlider = view.findViewById(R.id.sharpnessSlider);

        galleryRepository = new GalleryRepository(requireContext());
        sessionManager = new SessionManager(requireContext());
        executor = Executors.newSingleThreadExecutor();

        styleAdapter = new StyleAdapter(this);
        androidx.recyclerview.widget.RecyclerView styleList =
                view.findViewById(R.id.styleRecycler);
        styleList.setAdapter(styleAdapter);


        pickButton.setOnClickListener(v -> pickImageLauncher.launch("image/*"));
        pickSampleButton.setOnClickListener(v -> showSampleImagePicker());
        pickCustomStyleButton.setOnClickListener(v -> showSampleStylePicker());
        pickPhoneStyleButton.setOnClickListener(v -> pickStyleLauncher.launch("image/*"));
        createButton.setOnClickListener(v -> runStyleTransfer());
        applyAdjustmentsButton.setOnClickListener(v -> applyAdjustmentsToGeneratedImage());
        shareButton.setOnClickListener(v -> shareGeneratedImage());
        saveToDeviceButton.setOnClickListener(v -> requestSaveGeneratedImage());
        styleStrengthSlider.addOnChangeListener((slider, value, fromUser) -> updateStyleStrengthText(value));
        brightnessSlider.addOnChangeListener((slider, value, fromUser) -> onAdjustmentSliderChanged(fromUser));
        contrastSlider.addOnChangeListener((slider, value, fromUser) -> onAdjustmentSliderChanged(fromUser));
        saturationSlider.addOnChangeListener((slider, value, fromUser) -> onAdjustmentSliderChanged(fromUser));
        sharpnessSlider.addOnChangeListener((slider, value, fromUser) -> onAdjustmentSliderChanged(fromUser));
        updateStyleStrengthText(styleStrengthSlider.getValue());
        updateAdjustmentTexts();
        createButton.setEnabled(false);
        applyAdjustmentsButton.setEnabled(false);
        shareButton.setEnabled(false);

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
        if (customStyleBitmap != null) {
            customStyleBitmap.recycle();
            customStyleBitmap = null;
            customStyleName = null;
        }
        selectedStyleName = style.displayName;
        if (engineReady && engine != null) {
            applySelectedStyle();
        }
    }

    private void applySelectedStyle() {
        if (customStyleBitmap != null) {
            engine.setStyleImage(customStyleBitmap);
            selectedStyleName = customStyleName != null
                    ? customStyleName
                    : getString(R.string.custom_style_name);
            return;
        }
        ArtStyle style = styleAdapter.getSelectedStyle();
        Bitmap styleBitmap = BitmapUtils.drawableToBitmap(requireContext(), style.previewDrawableId, 512);
        engine.setStyleImage(styleBitmap);
        selectedStyleName = style.displayName;
    }

    private void runStyleTransfer() {
        if (!engineReady || (selectedUri == null && selectedAssetPath == null)) {
            return;
        }
        if (customStyleBitmap != null) {
            engine.setStyleImage(customStyleBitmap);
            selectedStyleName = customStyleName != null
                    ? customStyleName
                    : getString(R.string.custom_style_name);
        } else {
            ArtStyle selectedStyle = styleAdapter.getSelectedStyle();
            Bitmap styleBitmap = BitmapUtils.drawableToBitmap(
                    requireContext(),
                    selectedStyle.previewDrawableId,
                    512
            );
            engine.setStyleImage(styleBitmap);
            selectedStyleName = selectedStyle.displayName;
        }
        float styleStrength = styleStrengthSlider.getValue() / 100f;
        int styleStrengthPercent = Math.round(styleStrengthSlider.getValue());

        createButton.setEnabled(false);
        pickButton.setEnabled(false);
        pickSampleButton.setEnabled(false);
        pickCustomStyleButton.setEnabled(false);
        pickPhoneStyleButton.setEnabled(false);
        styleStrengthSlider.setEnabled(false);
        saveToDeviceButton.setEnabled(false);
        shareButton.setEnabled(false);
        applyAdjustmentsButton.setEnabled(false);
        progressBar.setVisibility(View.VISIBLE);
        statusText.setText(R.string.processing);

        executor.execute(() -> {
            try {
                Bitmap content = selectedAssetPath != null
                        ? BitmapUtils.loadFromAsset(requireContext(), selectedAssetPath, 1600)
                        : BitmapUtils.loadFromUri(requireContext(), selectedUri, 1600);
                Bitmap result = engine.transfer(content, styleStrength);
                GalleryRepository repository = galleryRepository;
                String styleName = selectedStyleName;
                long itemId = repository.saveImage(
                        sessionManager.getUserId(),
                        result,
                        styleName,
                        getString(R.string.history_type_style_transfer),
                        styleStrengthPercent,
                        0,
                        0,
                        0,
                        0
                ).id;
                requireActivity().runOnUiThread(() -> {
                    currentGalleryItemId = itemId;
                    currentContentBitmap = content;
                    generatedBaseBitmap = result;
                    generatedBitmap = result;
                    previewImage.showComparison(content, result);
                    progressBar.setVisibility(View.GONE);
                    statusText.setText(R.string.create_success);
                    Toast.makeText(requireContext(), R.string.saved_to_gallery, Toast.LENGTH_SHORT).show();
                    createButton.setEnabled(true);
                    pickButton.setEnabled(true);
                    pickSampleButton.setEnabled(true);
                    pickCustomStyleButton.setEnabled(true);
                    pickPhoneStyleButton.setEnabled(true);
                    styleStrengthSlider.setEnabled(true);
                    saveToDeviceButton.setEnabled(true);
                    shareButton.setEnabled(true);
                    applyAdjustmentsButton.setEnabled(true);
                });
            } catch (Exception e) {
                requireActivity().runOnUiThread(() -> {
                    progressBar.setVisibility(View.GONE);
                    statusText.setText(getString(R.string.create_failed, e.getMessage()));
                    createButton.setEnabled(true);
                    pickButton.setEnabled(true);
                    pickSampleButton.setEnabled(true);
                    pickCustomStyleButton.setEnabled(true);
                    pickPhoneStyleButton.setEnabled(true);
                    styleStrengthSlider.setEnabled(true);
                    saveToDeviceButton.setEnabled(generatedBitmap != null);
                    shareButton.setEnabled(generatedBitmap != null);
                    applyAdjustmentsButton.setEnabled(generatedBaseBitmap != null);
                });
            }
        });
    }

    private void updateStyleStrengthText(float value) {
        styleStrengthText.setText(getString(R.string.style_strength_value, Math.round(value)));
    }

    private void updateAdjustmentTexts() {
        brightnessText.setText(getString(R.string.brightness_value, Math.round(brightnessSlider.getValue())));
        contrastText.setText(getString(R.string.contrast_value, Math.round(contrastSlider.getValue())));
        saturationText.setText(getString(R.string.saturation_value, Math.round(saturationSlider.getValue())));
        sharpnessText.setText(getString(R.string.sharpness_value, Math.round(sharpnessSlider.getValue())));
    }

    private void onAdjustmentSliderChanged(boolean fromUser) {
        updateAdjustmentTexts();
        if (fromUser) {
            previewAdjustmentsDebounced();
        }
    }

    private void previewAdjustmentsDebounced() {
        if (generatedBaseBitmap == null || currentContentBitmap == null) {
            return;
        }
        if (pendingAdjustmentPreview != null) {
            adjustmentHandler.removeCallbacks(pendingAdjustmentPreview);
        }
        pendingAdjustmentPreview = this::previewAdjustments;
        adjustmentHandler.postDelayed(pendingAdjustmentPreview, 180);
    }

    private void previewAdjustments() {
        if (generatedBaseBitmap == null || currentContentBitmap == null || executor == null) {
            return;
        }

        int brightness = Math.round(brightnessSlider.getValue());
        int contrast = Math.round(contrastSlider.getValue());
        int saturation = Math.round(saturationSlider.getValue());
        int sharpness = Math.round(sharpnessSlider.getValue());
        int requestId = ++adjustmentPreviewRequestId;

        executor.execute(() -> {
            Bitmap adjusted = BitmapUtils.applyAdjustments(
                    generatedBaseBitmap,
                    brightness,
                    contrast,
                    saturation,
                    sharpness
            );
            if (!isAdded()) {
                adjusted.recycle();
                return;
            }
            requireActivity().runOnUiThread(() -> {
                if (requestId != adjustmentPreviewRequestId) {
                    adjusted.recycle();
                    return;
                }
                if (generatedBitmap != null && generatedBitmap != generatedBaseBitmap) {
                    generatedBitmap.recycle();
                }
                generatedBitmap = adjusted;
                previewImage.showComparison(currentContentBitmap, adjusted);
                saveToDeviceButton.setEnabled(true);
                shareButton.setEnabled(true);
                applyAdjustmentsButton.setEnabled(true);
            });
        });
    }

    private void applyAdjustmentsToGeneratedImage() {
        if (generatedBaseBitmap == null || currentContentBitmap == null) {
            return;
        }
        int brightness = Math.round(brightnessSlider.getValue());
        int contrast = Math.round(contrastSlider.getValue());
        int saturation = Math.round(saturationSlider.getValue());
        int sharpness = Math.round(sharpnessSlider.getValue());

        applyAdjustmentsButton.setEnabled(false);
        shareButton.setEnabled(false);
        saveToDeviceButton.setEnabled(false);
        progressBar.setVisibility(View.VISIBLE);
        statusText.setText(R.string.applying_adjustments);

        executor.execute(() -> {
            try {
                Bitmap adjusted = BitmapUtils.applyAdjustments(
                        generatedBaseBitmap,
                        brightness,
                        contrast,
                        saturation,
                        sharpness
                );
                if (currentGalleryItemId > 0) {
                    galleryRepository.updateImageEdits(
                            sessionManager.getUserId(),
                            currentGalleryItemId,
                            adjusted,
                            brightness,
                            contrast,
                            saturation,
                            sharpness
                    );
                }
                requireActivity().runOnUiThread(() -> {
                    if (generatedBitmap != null && generatedBitmap != generatedBaseBitmap) {
                        generatedBitmap.recycle();
                    }
                    generatedBitmap = adjusted;
                    previewImage.showComparison(currentContentBitmap, adjusted);
                    progressBar.setVisibility(View.GONE);
                    statusText.setText(R.string.adjustments_applied);
                    applyAdjustmentsButton.setEnabled(true);
                    shareButton.setEnabled(true);
                    saveToDeviceButton.setEnabled(true);
                });
            } catch (Exception e) {
                requireActivity().runOnUiThread(() -> {
                    progressBar.setVisibility(View.GONE);
                    statusText.setText(getString(R.string.adjustments_failed, e.getMessage()));
                    applyAdjustmentsButton.setEnabled(true);
                    shareButton.setEnabled(generatedBitmap != null);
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
            labels[i] = getAssetImageLabel(sampleImages.get(i));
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
        generatedBaseBitmap = null;
        currentGalleryItemId = -1;
        previewImage.clearComparison();
        try {
            Bitmap sample = BitmapUtils.loadFromAsset(requireContext(), assetPath, 1600);
            previewImage.setImageBitmap(sample);
            statusText.setText(R.string.image_selected);
            createButton.setEnabled(engineReady);
            saveToDeviceButton.setEnabled(false);
            shareButton.setEnabled(false);
            applyAdjustmentsButton.setEnabled(false);
        } catch (IOException e) {
            Toast.makeText(requireContext(), e.getMessage(), Toast.LENGTH_SHORT).show();
        }
    }

    private void showSampleStylePicker() {
        List<String> sampleImages = getSampleImages();
        if (sampleImages.isEmpty()) {
            Toast.makeText(requireContext(), R.string.sample_styles_empty, Toast.LENGTH_SHORT).show();
            return;
        }
        String[] labels = new String[sampleImages.size()];
        for (int i = 0; i < sampleImages.size(); i++) {
            labels[i] = getAssetImageLabel(sampleImages.get(i));
        }
        new AlertDialog.Builder(requireContext())
                .setTitle(R.string.sample_styles_title)
                .setItems(labels, (dialog, which) -> selectSampleStyle(sampleImages.get(which)))
                .show();
    }

    private void selectSampleStyle(String assetPath) {
        try {
            if (customStyleBitmap != null) {
                customStyleBitmap.recycle();
            }
            customStyleBitmap = BitmapUtils.loadFromAsset(requireContext(), assetPath, 512);
            customStyleName = getAssetImageLabel(assetPath);
            selectedStyleName = customStyleName;
            if (engineReady && engine != null) {
                engine.setStyleImage(customStyleBitmap);
            }
            Toast.makeText(requireContext(), R.string.custom_style_selected, Toast.LENGTH_SHORT).show();
        } catch (IOException e) {
            Toast.makeText(requireContext(), e.getMessage(), Toast.LENGTH_SHORT).show();
        }
    }

    private String getAssetImageLabel(String assetPath) {
        return assetPath.substring("sample_images/".length());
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

    private void shareGeneratedImage() {
        Bitmap bitmap = generatedBitmap;
        if (bitmap == null) {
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
        if (pendingAdjustmentPreview != null) {
            adjustmentHandler.removeCallbacks(pendingAdjustmentPreview);
        }
        if (engine != null) {
            engine.close();
        }
        if (customStyleBitmap != null) {
            customStyleBitmap.recycle();
        }
        if (executor != null) {
            executor.shutdownNow();
        }
        super.onDestroyView();
    }
}
