package cn.notechnoart.lumen;

import android.Manifest;
import android.app.Activity;
import android.content.pm.PackageManager;
import android.graphics.ImageFormat;
import android.graphics.Matrix;
import android.graphics.Rect;
import android.graphics.SurfaceTexture;
import android.hardware.camera2.CameraAccessException;
import android.hardware.camera2.CameraCaptureSession;
import android.hardware.camera2.CameraCharacteristics;
import android.hardware.camera2.CameraDevice;
import android.hardware.camera2.CameraManager;
import android.hardware.camera2.CaptureRequest;
import android.hardware.camera2.CaptureResult;
import android.hardware.camera2.TotalCaptureResult;
import android.hardware.camera2.params.MeteringRectangle;
import android.hardware.camera2.params.StreamConfigurationMap;
import android.media.Image;
import android.media.ImageReader;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.Looper;
import android.os.SystemClock;
import android.util.LongSparseArray;
import android.util.Range;
import android.util.Size;
import android.view.Surface;
import android.view.TextureView;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;

/** Estimates full-frame or centre-square EV100 using timestamp-matched camera data. */
final class CameraMeter implements TextureView.SurfaceTextureListener {
    interface Listener {
        void onSample(double ev100, double aperture, long exposureNs, int iso,
                      boolean averaged, String note);
        void onStatus(String reason);
    }

    // Serialise opening and closing across Activity recreation. Keep this looper alive
    // for late CameraDevice callbacks, including onOpened after a quick stop().
    private static final class Worker {
        static final Handler handler;
        static {
            HandlerThread thread = new HandlerThread("Lumen-Camera2");
            thread.start();
            handler = new Handler(thread.getLooper());
        }
    }

    private final Activity activity;
    private final TextureView preview;
    private final Listener listener;
    private final Handler main = new Handler(Looper.getMainLooper());
    private volatile Run current;
    private boolean requestedCenter;

    CameraMeter(Activity activity, TextureView preview, Listener listener) {
        this.activity = activity;
        this.preview = preview;
        this.listener = listener;
    }

    void start() {
        start(false);
    }

    void start(boolean centerNit) {
        if (current != null && requestedCenter == centerNit) return;
        endRun();
        requestedCenter = centerNit;
        preview.setSurfaceTextureListener(this);
        SurfaceTexture texture = preview.getSurfaceTexture();
        if (texture != null) onSurfaceTextureAvailable(texture, preview.getWidth(), preview.getHeight());
        else listener.onStatus("正在准备取景框");
    }

    void stop() {
        if (preview.getSurfaceTextureListener() == this) preview.setSurfaceTextureListener(null);
        endRun();
    }

    private void endRun() {
        Run old = current;
        current = null;
        if (old != null) {
            main.removeCallbacks(old.watchdog);
            Worker.handler.post(old::close);
        }
    }

    @Override public void onSurfaceTextureAvailable(SurfaceTexture texture, int w, int h) {
        endRun();
        Run run = new Run(texture, preview.getDisplay() == null ? 0 : preview.getDisplay().getRotation() * 90,
                requestedCenter);
        current = run;
        main.postDelayed(run.watchdog, 7000);
        Worker.handler.post(run::open);
        listener.onStatus("正在开启后置相机");
    }

    @Override public void onSurfaceTextureSizeChanged(SurfaceTexture texture, int w, int h) {
        if (current != null) current.transform(w, h);
    }

    @Override public boolean onSurfaceTextureDestroyed(SurfaceTexture texture) {
        endRun();
        listener.onStatus("等待相机预览");
        return true;
    }

    @Override public void onSurfaceTextureUpdated(SurfaceTexture texture) {}

    static double ev100(double aperture, long exposureNs, double effectiveIso) {
        if (!(aperture > 0 && exposureNs > 0 && effectiveIso > 0)) return Photometry.NONE;
        double seconds = exposureNs / 1e9;
        return Photometry.log2(aperture * aperture / seconds * (100 / effectiveIso));
    }

    private final class Run extends CameraDevice.StateCallback {
        final SurfaceTexture texture;
        final int rotation;
        final boolean centerNit;
        final Handler worker = Worker.handler;
        final Runnable watchdog = () -> fail("相机无响应，请重新开启测光");
        CameraDevice device;
        CameraCaptureSession session;
        Surface surface;
        CameraCharacteristics info;
        ImageReader reader;
        boolean canAverage;
        final LongSparseArray<TotalCaptureResult> results = new LongSparseArray<>();
        final LongSparseArray<Frame> images = new LongSparseArray<>();
        final Runnable pairingTimeout = this::fallback;
        long lastTimestamp = Long.MIN_VALUE;
        int orientation;
        volatile Size size;
        boolean retried;

        Run(SurfaceTexture texture, int rotation, boolean centerNit) {
            this.texture = texture;
            this.rotation = rotation;
            this.centerNit = centerNit;
        }

        void open() {
            if (current != this) return;
            if (activity.checkSelfPermission(Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) {
                fail("请先允许相机权限");
                return;
            }
            try {
                CameraManager manager = activity.getSystemService(CameraManager.class);
                for (String id : manager.getCameraIdList()) {
                    CameraCharacteristics c = manager.getCameraCharacteristics(id);
                    if (!Integer.valueOf(CameraCharacteristics.LENS_FACING_BACK)
                            .equals(c.get(CameraCharacteristics.LENS_FACING))) continue;
                    StreamConfigurationMap map = c.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP);
                    Size[] sizes = map == null ? null : map.getOutputSizes(SurfaceTexture.class);
                    if (sizes == null || sizes.length == 0) continue;
                    info = c;
                    Integer degrees = c.get(CameraCharacteristics.SENSOR_ORIENTATION);
                    orientation = degrees == null ? 90 : degrees;
                    size = chooseSize(sizes, map.getOutputSizes(ImageFormat.YUV_420_888));
                    if (current == this) manager.openCamera(id, this, worker);
                    return;
                }
                fail("未找到可用的后置相机");
            } catch (SecurityException e) {
                fail("请检查相机权限");
            } catch (CameraAccessException e) {
                if (e.getReason() == CameraAccessException.CAMERA_IN_USE ||
                        e.getReason() == CameraAccessException.MAX_CAMERAS_IN_USE) busy();
                else fail("无法访问相机，请检查系统权限");
            } catch (RuntimeException e) {
                fail("无法开启后置相机");
            }
        }

        void busy() {
            if (retried) fail("相机被占用，请关闭其他相机应用");
            else {
                retried = true;
                worker.postDelayed(this::open, 450);
            }
        }

        Size chooseSize(Size[] choices, Size[] yuv) {
            ArrayList<Size> common = new ArrayList<>(Arrays.asList(choices));
            if (yuv == null) common.clear();
            else common.retainAll(Arrays.asList(yuv));
            common.removeIf(s -> s.getWidth() > 1920 || s.getHeight() > 1080);
            canAverage = !common.isEmpty();
            return Collections.min(canAverage ? common : Arrays.asList(choices), Comparator.comparingDouble(s -> {
                double diff = Math.abs(Math.log((double) s.getWidth() / s.getHeight() * .75));
                return 8 * diff + Math.abs(Math.log(s.getWidth() / 960.0))
                        + (s.getWidth() > 1920 || s.getHeight() > 1080 ? 10 : 0);
            }));
        }

        // TextureView already applies the sensor mount rotation. Undo its stretch,
        // fit the complete field of view and correct display rotation.
        void transform(int w, int h) {
            if (size == null || w <= 0 || h <= 0) return;
            boolean rotated = (orientation + rotation) % 180 != 0;
            float scale = Math.min((float) w / (rotated ? size.getHeight() : size.getWidth()),
                    (float) h / (rotated ? size.getWidth() : size.getHeight()));
            boolean swap = orientation % 180 != 0;
            float sx = scale * (swap ? size.getHeight() : size.getWidth()) / w;
            float sy = scale * (swap ? size.getWidth() : size.getHeight()) / h;
            Matrix m = new Matrix();
            m.setScale(sx, sy, w / 2f, h / 2f);
            m.postRotate(-rotation, w / 2f, h / 2f);
            preview.setTransform(m);
        }

        @Override
        public void onOpened(CameraDevice camera) {
            if (current != this) {
                camera.close();
                return;
            }
            device = camera;
            main.post(() -> {
                if (current == this) {
                    preview.setOpaque(false);
                    transform(preview.getWidth(), preview.getHeight());
                }
            });
            try {
                texture.setDefaultBufferSize(size.getWidth(), size.getHeight());
                surface = new Surface(texture);
            } catch (RuntimeException e) {
                fail("无法启动相机预览");
                return;
            }
            if (canAverage) {
                try {
                    reader = ImageReader.newInstance(size.getWidth(), size.getHeight(),
                            ImageFormat.YUV_420_888, 3);
                    reader.setOnImageAvailableListener(this::readImage, worker);
                } catch (RuntimeException e) {
                    releaseReader();
                }
            }
            configure();
        }

        @SuppressWarnings("deprecation")
        void configure() {
            if (current != this) return;
            ImageReader intended = reader;
            try {
                device.createCaptureSession(intended == null ? Collections.singletonList(surface)
                                : Arrays.asList(surface, intended.getSurface()),
                        new CameraCaptureSession.StateCallback() {
                            @Override public void onConfigured(CameraCaptureSession configured) {
                                if (current != Run.this || intended != reader) {
                                    configured.close();
                                    return;
                                }
                                session = configured;
                                beginPreview(centerNit);
                            }

                            @Override public void onConfigureFailed(CameraCaptureSession failed) {
                                if (current == Run.this && intended == reader) fallback();
                            }
                        }, worker);
            } catch (CameraAccessException | RuntimeException e) {
                fallback();
            }
        }

        void fallback() {
            if (current != this) return;
            if (reader == null) {
                fail("无法启动相机预览");
                return;
            }
            if (session != null) session.close();
            session = null;
            releaseReader();
            invalid("正在切换到相机自动曝光");
            main.removeCallbacks(watchdog);
            main.postDelayed(watchdog, 6000);
            configure();
        }

        void releaseReader() {
            worker.removeCallbacks(pairingTimeout);
            if (reader != null) {
                reader.setOnImageAvailableListener(null, null);
                reader.close();
                reader = null;
            }
            images.clear();
            results.clear();
        }

        // The active sensor can have a different aspect ratio to the output.
        // Map the centred, full-preview square through the stream's centre crop.
        MeteringRectangle centerRegion() {
            Integer max = info.get(CameraCharacteristics.CONTROL_MAX_REGIONS_AE);
            Rect active = info.get(CameraCharacteristics.SENSOR_INFO_ACTIVE_ARRAY_SIZE);
            if (max == null || max < 1 || active == null || active.isEmpty()) return null;
            double scale = Math.min((double) active.width() / size.getWidth(),
                    (double) active.height() / size.getHeight());
            int side = Math.max(1, (int) Math.round(Math.min(size.getWidth(), size.getHeight())
                    * scale * FrameAverage.CENTER_FRACTION));
            return new MeteringRectangle((active.width() - side) / 2, (active.height() - side) / 2,
                    side, side, MeteringRectangle.METERING_WEIGHT_MAX);
        }

        void beginPreview(boolean requestCenterAe) {
            try {
                CaptureRequest.Builder b = device.createCaptureRequest(CameraDevice.TEMPLATE_PREVIEW);
                b.addTarget(surface);
                if (reader != null) b.addTarget(reader.getSurface());
                // Centre AE helps protect the target from clipping. The actual
                // sampled region is fixed by FrameAverage independently of AE.
                b.set(CaptureRequest.CONTROL_MODE, CaptureRequest.CONTROL_MODE_AUTO);
                b.set(CaptureRequest.CONTROL_AE_MODE, CaptureRequest.CONTROL_AE_MODE_ON);
                b.set(CaptureRequest.CONTROL_AE_EXPOSURE_COMPENSATION, 0);
                if (requestCenterAe) {
                    MeteringRectangle area = centerRegion();
                    if (area != null) b.set(CaptureRequest.CONTROL_AE_REGIONS, new MeteringRectangle[]{area});
                }
                session.setRepeatingRequest(b.build(), frames, worker);
                if (reader != null) worker.postDelayed(pairingTimeout, 2500);
            } catch (CameraAccessException | RuntimeException e) {
                // Keep the YUV square when a HAL rejects its optional AE region.
                if (requestCenterAe) beginPreview(false);
                else fallback();
            }
        }

        // Images and results can arrive in either order. Only pair an exact sensor
        // timestamp. Store small derived values, never an Image or a plane buffer.
        void readImage(ImageReader source) {
            if (current != this || source != reader) return;
            long timestamp;
            Frame frame;
            try (Image image = source.acquireLatestImage()) {
                if (image == null) return;
                timestamp = image.getTimestamp();
                if (timestamp <= lastTimestamp) return;
                double correction = FrameAverage.correction(image, centerNit);
                // An unsupported image layout also triggers the pairing timeout.
                if (!Double.isFinite(correction) && FrameAverage.warning().isEmpty()) return;
                frame = new Frame(correction, FrameAverage.warning());
            } catch (RuntimeException e) {
                fallback();
                return;
            }
            images.put(timestamp, frame);
            match(timestamp);
        }

        void match(long timestamp) {
            Frame image = images.get(timestamp);
            TotalCaptureResult result = results.get(timestamp);
            if (image != null && result != null) {
                lastTimestamp = timestamp;
                worker.removeCallbacks(pairingTimeout);
                worker.postDelayed(pairingTimeout, 1800);
                measure(result, image);
            }
            // acquireLatestImage may omit frames. Bound both queues even on a
            // camera that does not provide matching timestamps.
            while (images.size() > 0 && (images.size() > 16 || images.keyAt(0) <= lastTimestamp)) images.removeAt(0);
            while (results.size() > 0 && (results.size() > 16 || results.keyAt(0) <= lastTimestamp)) results.removeAt(0);
        }

        final CameraCaptureSession.CaptureCallback frames = new CameraCaptureSession.CaptureCallback() {
            @Override public void onCaptureCompleted(CameraCaptureSession s, CaptureRequest request,
                                                     TotalCaptureResult result) {
                if (current != Run.this || s != session) return;
                main.removeCallbacks(watchdog);
                main.postDelayed(watchdog, 3000);
                if (reader == null) {
                    measure(result, null);
                    return;
                }
                Long timestamp = result.get(CaptureResult.SENSOR_TIMESTAMP);
                if (timestamp == null || timestamp <= lastTimestamp) return;
                results.put(timestamp, result);
                match(timestamp);
            }
        };

        final Sample[] window = new Sample[5];
        int count, index;
        long lastOutput, unsettledSince;
        String status;

        void invalid(String reason) {
            count = index = 0;
            if (reason.equals(status)) return;
            status = reason;
            main.post(() -> { if (current == this) listener.onStatus(reason); });
        }

        void measure(TotalCaptureResult r, Frame image) {
            long now = SystemClock.elapsedRealtime();
            Integer ae = r.get(CaptureResult.CONTROL_AE_STATE);
            boolean dim = Integer.valueOf(CaptureResult.CONTROL_AE_STATE_FLASH_REQUIRED).equals(ae);
            boolean searching = ae != null && ae != CaptureResult.CONTROL_AE_STATE_CONVERGED && !dim;
            if (searching) {
                if (unsettledSince == 0) unsettledSince = now;
                // Some HALs report SEARCHING indefinitely, even on stationary scenes.
                // After a short grace period accept only low-variance samples.
                if (now - unsettledSince < 1000) {
                    invalid("正在调整曝光");
                    return;
                }
            }
            Float f = r.get(CaptureResult.LENS_APERTURE);
            if (f == null) {
                float[] fixed = info.get(CameraCharacteristics.LENS_INFO_AVAILABLE_APERTURES);
                if (fixed != null && fixed.length == 1) f = fixed[0];
            }
            Long ns = r.get(CaptureResult.SENSOR_EXPOSURE_TIME);
            Integer raw = r.get(CaptureResult.SENSOR_SENSITIVITY);
            Integer boost = r.get(CaptureResult.CONTROL_POST_RAW_SENSITIVITY_BOOST);
            if (f == null || !Float.isFinite(f) || f <= 0 || ns == null || ns <= 0 ||
                    raw == null || raw <= 0 || (boost != null && boost <= 0)) {
                invalid("相机未提供完整曝光参数");
                return;
            }
            double iso = raw * (boost == null ? 1.0 : boost / 100.0);
            Range<Long> times = info.get(CameraCharacteristics.SENSOR_INFO_EXPOSURE_TIME_RANGE);
            Range<Integer> gains = info.get(CameraCharacteristics.SENSOR_INFO_SENSITIVITY_RANGE);
            Long frame = r.get(CaptureResult.SENSOR_FRAME_DURATION);
            if (gains != null && times != null) {
                if (ns <= times.getLower() * 1.05 && iso <= gains.getLower() * 1.05) {
                    invalid("过亮，已到曝光下限");
                    return;
                }
                long longest = frame == null || frame <= 0 ? times.getUpper() : Math.min(frame, times.getUpper());
                if (ns >= longest * 0.96 && raw >= gains.getUpper() * 0.98) {
                    invalid("过暗，已到曝光上限");
                    return;
                }
            }
            String note = dim ? "低光，仅供参考" : ae == null ? "曝光状态未知"
                    : searching ? "曝光未锁定，仅供参考" : "";
            double ev = ev100(f, ns, iso);
            if (image == null) {
                note = (centerNit ? "无法取样中心框，已回退相机自动曝光" : "已回退相机自动曝光")
                        + (note.isEmpty() ? "" : " · " + note);
            } else {
                if (!Double.isFinite(image.correction)) {
                    invalid(image.warning.isEmpty() ? "画面无法测光" : image.warning);
                    return;
                }
                ev += image.correction;
                if (!image.warning.isEmpty()) note = image.warning;
            }
            window[index] = new Sample(ev, f, ns, (int) Math.round(iso), image != null, note);
            index = (index + 1) % window.length;
            count = Math.min(count + 1, window.length);
            if (count < window.length || now - lastOutput < 160) return;
            // All data in a reported sample comes from one median-EV frame.
            Sample[] sorted = window.clone();
            Arrays.sort(sorted, Comparator.comparingDouble(sample -> sample.ev));
            if ((ae == null || searching) && sorted[4].ev - sorted[0].ev > 0.25) {
                invalid("曝光波动，请保持手机稳定");
                return;
            }
            Sample selected = sorted[2];
            if (!searching) unsettledSince = 0;
            lastOutput = now;
            status = null;
            main.post(() -> {
                if (current == this) listener.onSample(selected.ev, selected.aperture,
                        selected.ns, selected.iso, selected.averaged, selected.note);
            });
        }

        @Override public void onDisconnected(CameraDevice camera) {
            camera.close();
            fail("相机已断开，请重新开启测光");
        }

        @Override public void onError(CameraDevice camera, int error) {
            camera.close();
            if (current != this) return;
            if (device == null && (error == ERROR_CAMERA_IN_USE || error == ERROR_MAX_CAMERAS_IN_USE)) busy();
            else fail(error == ERROR_CAMERA_DISABLED ? "系统已禁用相机" : "相机异常，请重新开启测光");
        }

        void fail(String reason) {
            main.post(() -> {
                if (current != this) return;
                endRun();
                listener.onStatus(reason);
            });
        }

        void close() {
            if (session != null) session.close();
            if (device != null) device.close();
            releaseReader();
            if (surface != null) surface.release();
        }
    }

    private static final class Frame {
        final double correction;
        final String warning;

        Frame(double correction, String warning) {
            this.correction = correction;
            this.warning = warning == null ? "" : warning;
        }
    }

    private static final class Sample {
        final double ev, aperture;
        final long ns;
        final int iso;
        final boolean averaged;
        final String note;

        Sample(double ev, double aperture, long ns, int iso, boolean averaged, String note) {
            this.ev = ev;
            this.aperture = aperture;
            this.ns = ns;
            this.iso = iso;
            this.averaged = averaged;
            this.note = note;
        }
    }
}
