package EmployeeManagementSystem.faceattendance;

import nu.pattern.OpenCV;
import org.opencv.core.CvType;
import org.opencv.core.Mat;
import org.opencv.core.MatOfByte;
import org.opencv.core.Size;
import org.opencv.imgcodecs.Imgcodecs;
import org.opencv.objdetect.FaceDetectorYN;
import org.opencv.objdetect.FaceRecognizerSF;

import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.stream.ImageInputStream;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Iterator;

/**
 * REAL YuNet + SFace inference inside the Java monolith. This is an offline
 * recognition component, NOT an attendance authorization mechanism.
 *
 * No liveness / presentation-attack detection (PAD), no encrypted enrollment,
 * no one-time challenge, no request identity binding, and no fallback workflow
 * have been implemented. Consequently verify() ALWAYS denies authorization.
 * Do not register as a Spring bean or use in the live attendance gate yet.
 */
public final class OpenCvYuNetSFaceEngine implements FaceRecognitionEngine, FaceTemplateExtractor {
    private static final long MAX_IMAGE_BYTES = 3L * 1024 * 1024;
    private static final int MIN_SIDE = 160;
    private static final int MAX_SIDE = 1920;
    private static final long MAX_PIXELS = 3_000_000;
    // OpenCV Zoo example baseline. Not a validated employee attendance threshold.
    private static final double PROTOTYPE_COSINE_THRESHOLD = 0.363;

    private final Path yunet;
    private final Path sface;

    public OpenCvYuNetSFaceEngine(Path yunetModel, Path sfaceModel) {
        if (yunetModel == null || sfaceModel == null ||
                !Files.isRegularFile(yunetModel) || !Files.isRegularFile(sfaceModel)) {
            throw new IllegalArgumentException("FACE_MODEL_FILES_MISSING");
        }
        this.yunet = yunetModel.toAbsolutePath();
        this.sface = sfaceModel.toAbsolutePath();
        OpenCV.loadLocally(); // OpenPnP native OpenCV, in this Java process only.
    }

    /**
     * Generate a plaintext biometric embedding IN MEMORY only. The caller must
     * obtain approved, voluntary test input and must not persist the result.
     */
    @Override
    public byte[] createTemplate(byte[] jpegOrPng) {
        validateImageHeader(jpegOrPng);
        MatOfByte compressed = new MatOfByte(jpegOrPng);
        Mat image = null;
        Mat detections = new Mat();
        Mat aligned = new Mat();
        Mat feature = new Mat();
        Mat singleFace = null;
        try {
            image = Imgcodecs.imdecode(compressed, Imgcodecs.IMREAD_COLOR);
            if (image.empty() || image.cols() < MIN_SIDE || image.rows() < MIN_SIDE ||
                    (long) image.cols() * image.rows() > MAX_PIXELS) {
                throw new IllegalArgumentException("IMAGE_DECODE_FAILED_OR_DIMENSIONS_INVALID");
            }
            FaceDetectorYN detector = FaceDetectorYN.create(
                    yunet.toString(), "", new Size(320, 320), 0.9f, 0.3f, 5000);
            detector.setInputSize(new Size(image.cols(), image.rows()));
            detector.detect(image, detections);
            if (detections.rows() != 1 || detections.cols() != 15) {
                throw new IllegalArgumentException("EXACTLY_ONE_FACE_REQUIRED");
            }
            singleFace = detections.row(0);
            FaceRecognizerSF recognizer = FaceRecognizerSF.create(sface.toString(), "");
            recognizer.alignCrop(image, singleFace, aligned);
            recognizer.feature(aligned, feature);
            if (feature.empty() || feature.type() != CvType.CV_32FC1 ||
                    feature.total() * feature.channels() != SFaceEmbeddingCodec.DIMENSIONS) {
                throw new IllegalStateException("UNEXPECTED_SFACE_FEATURE_FORMAT");
            }
            float[] values = new float[SFaceEmbeddingCodec.DIMENSIONS];
            feature.get(0, 0, values);
            try { return SFaceEmbeddingCodec.encode(values); }
            finally { Arrays.fill(values, 0f); }
        } finally {
            if (singleFace != null) singleFace.release();
            feature.release();
            aligned.release();
            detections.release();
            if (image != null) image.release();
            compressed.release();
        }
    }

    @Override
    public FaceRecognitionResult verify(byte[] enrolledTemplate, byte[] cameraFrame) {
        float[] reference = null;
        float[] observed = null;
        byte[] capturedTemplate = null;
        try {
            reference = SFaceEmbeddingCodec.decode(enrolledTemplate);
            capturedTemplate = createTemplate(cameraFrame);
            observed = SFaceEmbeddingCodec.decode(capturedTemplate);
            boolean match = SFaceEmbeddingCodec.cosineSimilarity(reference, observed)
                    >= PROTOTYPE_COSINE_THRESHOLD;
            // Even if a matching face is detected, no liveness/PAD has passed.
            return new FaceRecognitionResult(match, false,
                    match ? "LIVENESS_NOT_IMPLEMENTED" : "FACE_NOT_MATCHED");
        } catch (Exception invalidOrUnavailable) {
            // Do not disclose model details or process a result as authorization.
            return new FaceRecognitionResult(false, false, "FACE_VERIFICATION_FAILED");
        } finally {
            if (capturedTemplate != null) Arrays.fill(capturedTemplate, (byte) 0);
            if (reference != null) Arrays.fill(reference, 0f);
            if (observed != null) Arrays.fill(observed, 0f);
        }
    }

    private static void validateImageHeader(byte[] data) {
        if (data == null || data.length < 100 || data.length > MAX_IMAGE_BYTES) {
            throw new IllegalArgumentException("IMAGE_SIZE_NOT_ALLOWED");
        }
        boolean jpeg = (data[0] & 0xff) == 0xff && (data[1] & 0xff) == 0xd8;
        boolean png = (data[0] & 0xff) == 0x89 && data[1] == 'P' && data[2] == 'N' && data[3] == 'G';
        if (!jpeg && !png) throw new IllegalArgumentException("ONLY_JPEG_OR_PNG_ALLOWED");
        try (ImageInputStream input = ImageIO.createImageInputStream(new ByteArrayInputStream(data))) {
            if (input == null) throw new IllegalArgumentException("UNREADABLE_IMAGE");
            Iterator<ImageReader> readers = ImageIO.getImageReaders(input);
            if (!readers.hasNext()) throw new IllegalArgumentException("UNSUPPORTED_IMAGE");
            ImageReader reader = readers.next();
            try {
                reader.setInput(input, true, true);
                int width = reader.getWidth(0);
                int height = reader.getHeight(0);
                if (width < MIN_SIDE || height < MIN_SIDE || width > MAX_SIDE ||
                        height > MAX_SIDE || (long) width * height > MAX_PIXELS) {
                    throw new IllegalArgumentException("IMAGE_DIMENSIONS_NOT_ALLOWED");
                }
            } finally { reader.dispose(); }
        } catch (IOException e) {
            throw new IllegalArgumentException("INVALID_IMAGE_HEADER", e);
        }
    }
}