package EmployeeManagementSystem.faceattendance;

import nu.pattern.OpenCV;
import org.opencv.core.CvType;
import org.opencv.core.Mat;
import org.opencv.core.MatOfByte;
import org.opencv.core.Rect;
import org.opencv.core.Scalar;
import org.opencv.core.Size;
import org.opencv.dnn.Dnn;
import org.opencv.dnn.Net;
import org.opencv.imgcodecs.Imgcodecs;
import org.opencv.imgproc.Imgproc;
import org.opencv.objdetect.FaceDetectorYN;
import org.opencv.objdetect.FaceRecognizerSF;

import java.nio.file.Path;
import java.util.Arrays;

/**
 * YuNet face detection with landmarks (for head turn), SFace face vectors and, when installed,
 * the MiniFASNetV2 anti-spoof model. Models are loaded once; OpenCV objects are not thread-safe,
 * so analysis is serialised.
 */
public final class OpenCvFaceAnalyzer implements FaceFrameAnalyzer {
    private static final int MIN_SIDE = 160;
    private static final long MAX_PIXELS = 3_000_000;
    /** The face must fill at least this share of the frame width, so a tiny face far away is refused. */
    private static final double MIN_FACE_WIDTH_SHARE = 0.15;
    private static final Size PAD_INPUT = new Size(80, 80);
    private static final double PAD_CROP_SCALE = 2.7;
    /** MiniFASNetV2 class index for a real face (0 and 2 are attack types). */
    private static final int PAD_REAL_CLASS = 1;

    private final FaceDetectorYN detector;
    private final FaceRecognizerSF recognizer;
    private final Net antiSpoof;

    public OpenCvFaceAnalyzer(Path yunetModel, Path sfaceModel, Path antiSpoofModelOrNull) {
        OpenCV.loadLocally();
        this.detector = FaceDetectorYN.create(yunetModel.toAbsolutePath().toString(), "", new Size(320, 320), 0.9f, 0.3f, 5000);
        this.recognizer = FaceRecognizerSF.create(sfaceModel.toAbsolutePath().toString(), "");
        if (antiSpoofModelOrNull == null) {
            this.antiSpoof = null;
        } else {
            Net net = Dnn.readNetFromONNX(antiSpoofModelOrNull.toAbsolutePath().toString());
            if (net.empty()) throw new IllegalStateException("Anti-spoof model could not be loaded");
            this.antiSpoof = net;
        }
    }

    @Override
    public boolean antiSpoofAvailable() {
        return antiSpoof != null;
    }

    @Override
    public synchronized FaceFrameAnalysis analyze(byte[] jpegOrPng) {
        OpenCvYuNetSFaceEngine.validateImageHeader(jpegOrPng);
        MatOfByte compressed = new MatOfByte(jpegOrPng);
        Mat image = null;
        Mat detections = new Mat();
        Mat aligned = new Mat();
        Mat feature = new Mat();
        Mat face = null;
        try {
            image = Imgcodecs.imdecode(compressed, Imgcodecs.IMREAD_COLOR);
            if (image.empty() || image.cols() < MIN_SIDE || image.rows() < MIN_SIDE ||
                    (long) image.cols() * image.rows() > MAX_PIXELS) {
                throw new IllegalArgumentException("IMAGE_DECODE_FAILED_OR_DIMENSIONS_INVALID");
            }
            detector.setInputSize(new Size(image.cols(), image.rows()));
            detector.detect(image, detections);
            if (detections.rows() != 1 || detections.cols() != 15) {
                throw new IllegalArgumentException("EXACTLY_ONE_FACE_REQUIRED");
            }
            float[] d = new float[15];
            detections.get(0, 0, d);
            if (d[2] < image.cols() * MIN_FACE_WIDTH_SHARE) throw new IllegalArgumentException("FACE_TOO_SMALL");
            double yaw = yaw(d);

            face = detections.row(0);
            recognizer.alignCrop(image, face, aligned);
            recognizer.feature(aligned, feature);
            if (feature.empty() || feature.type() != CvType.CV_32FC1 ||
                    feature.total() * feature.channels() != SFaceEmbeddingCodec.DIMENSIONS) {
                throw new IllegalStateException("UNEXPECTED_SFACE_FEATURE_FORMAT");
            }
            float[] values = new float[SFaceEmbeddingCodec.DIMENSIONS];
            feature.get(0, 0, values);
            byte[] template;
            try { template = SFaceEmbeddingCodec.encode(values); }
            finally { Arrays.fill(values, 0f); }

            double pad = antiSpoof == null ? Double.NaN : realFaceScore(image, d);
            return new FaceFrameAnalysis(template, yaw, pad);
        } finally {
            if (face != null) face.release();
            feature.release();
            aligned.release();
            detections.release();
            if (image != null) image.release();
            compressed.release();
        }
    }

    /**
     * YuNet landmarks: [4,5] the person's right eye, [6,7] left eye, [8,9] nose tip.
     * In an unmirrored camera image the person's left is the image's right, so a head turned
     * to the person's left moves the nose towards higher x: positive yaw.
     */
    static double yaw(float[] d) {
        double eyeDistance = Math.abs(d[6] - d[4]);
        if (eyeDistance < 1) throw new IllegalArgumentException("FACE_LANDMARKS_UNUSABLE");
        double eyeMiddle = (d[4] + d[6]) / 2.0;
        return (d[8] - eyeMiddle) / eyeDistance;
    }

    /** MiniFASNetV2 reference crop: the face box enlarged 2.7 times, clipped to the image, 80x80, raw BGR. */
    private double realFaceScore(Mat image, float[] d) {
        double boxW = Math.max(1, d[2]);
        double boxH = Math.max(1, d[3]);
        double scale = Math.min(PAD_CROP_SCALE, Math.min((image.cols() - 1.0) / boxW, (image.rows() - 1.0) / boxH));
        double w = boxW * scale, h = boxH * scale;
        double cx = d[0] + boxW / 2.0, cy = d[1] + boxH / 2.0;
        int left = Math.max(0, (int) (cx - w / 2.0));
        int top = Math.max(0, (int) (cy - h / 2.0));
        int right = Math.min(image.cols() - 1, (int) (cx + w / 2.0));
        int bottom = Math.min(image.rows() - 1, (int) (cy + h / 2.0));
        if (right <= left || bottom <= top) throw new IllegalArgumentException("EMPTY_FACE_CROP");
        Mat region = new Mat(image, new Rect(left, top, right - left + 1, bottom - top + 1));
        Mat resized = new Mat();
        Mat blob = new Mat();
        Mat output = new Mat();
        try {
            Imgproc.resize(region, resized, PAD_INPUT);
            blob = Dnn.blobFromImage(resized, 1.0, PAD_INPUT, new Scalar(0, 0, 0), false, false, CvType.CV_32F);
            antiSpoof.setInput(blob);
            output = antiSpoof.forward();
            if (output.total() != 3) throw new IllegalStateException("UNEXPECTED_ANTI_SPOOF_OUTPUT");
            float[] logits = new float[3];
            output.reshape(1, 1).get(0, 0, logits);
            double max = Math.max(logits[0], Math.max(logits[1], logits[2]));
            double sum = 0, real = 0;
            for (int i = 0; i < 3; i++) {
                if (!Float.isFinite(logits[i])) throw new IllegalStateException("NONFINITE_ANTI_SPOOF_OUTPUT");
                double e = Math.exp(logits[i] - max);
                sum += e;
                if (i == PAD_REAL_CLASS) real = e;
            }
            return real / sum;
        } finally {
            output.release();
            blob.release();
            resized.release();
            region.release();
        }
    }
}
