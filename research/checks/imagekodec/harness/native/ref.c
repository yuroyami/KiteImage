/* In-process timing of the native decoders a platform loader uses, on one thread.
 *   ref <file> [targetWidth] [millis]
 * JPEG: libjpeg-turbo (TurboJPEG API, islow DCT, fancy upsampling); with a target width it takes the
 *       largest of the 1/2, 1/4 and 1/8 DCT scales that still covers it, as Android's BitmapFactory does.
 * PNG: libpng. WebP: libwebp (and its own scaler with a target). AVIF: libavif with dav1d or libgav1.
 * JXL: libjxl. HEIC: libheif with libde265. Output is always 8-bit BGRA or RGBA. */
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <time.h>
#include <turbojpeg.h>
#include <png.h>
#include <webp/decode.h>
#include <webp/demux.h>
#include <avif/avif.h>
#include <jxl/decode.h>
#include <libheif/heif.h>

static unsigned char *data; static size_t size; static int target, ow, oh, frames = 1;
static const char *what = "";
static double now(void) { struct timespec t; clock_gettime(CLOCK_MONOTONIC, &t); return t.tv_sec * 1e3 + t.tv_nsec / 1e6; }
static void die(const char *m) { fprintf(stderr, "FAIL %s\n", m); exit(1); }

static void jpeg(void) {
    what = "libjpeg-turbo";
    tjhandle h = tjInitDecompress();
    int w, hh, ss, cs;
    if (tjDecompressHeader3(h, data, size, &w, &hh, &ss, &cs)) die("jpeg header");
    int f = 1;
    if (target) while (f < 8 && w / (f * 2) >= target) f *= 2;
    tjscalingfactor s = { 1, f };
    ow = TJSCALED(w, s); oh = TJSCALED(hh, s);
    unsigned char *out = malloc((size_t) ow * oh * 4);
    if (tjDecompress2(h, data, size, out, ow, 0, oh, TJPF_BGRA, 0)) die("jpeg");
    free(out); tjDestroy(h);
}

typedef struct { size_t at; } Rd;
static void rd(png_structp p, png_bytep out, png_size_t n) { Rd *r = png_get_io_ptr(p); if (r->at + n > size) png_error(p, "eof"); memcpy(out, data + r->at, n); r->at += n; }
static void png(void) {
    what = "libpng";
    png_structp p = png_create_read_struct(PNG_LIBPNG_VER_STRING, 0, 0, 0); png_infop i = png_create_info_struct(p);
    if (setjmp(png_jmpbuf(p))) die("png");
    Rd r = { 0 }; png_set_read_fn(p, &r, rd); png_read_info(p, i);
    ow = png_get_image_width(p, i); oh = png_get_image_height(p, i);
    png_set_expand(p); png_set_strip_16(p); png_set_gray_to_rgb(p); png_set_bgr(p); png_set_filler(p, 255, PNG_FILLER_AFTER);
    png_read_update_info(p, i);
    unsigned char *out = malloc((size_t) ow * oh * 4); png_bytep *rows = malloc(sizeof(*rows) * oh);
    for (int y = 0; y < oh; y++) rows[y] = out + (size_t) y * ow * 4;
    png_read_image(p, rows); free(rows); free(out); png_destroy_read_struct(&p, &i, 0);
}

static void webp(void) {
    what = "libwebp";
    WebPDecoderConfig c; WebPInitDecoderConfig(&c);
    if (WebPGetFeatures(data, size, &c.input) != VP8_STATUS_OK) die("webp header");
    if (c.input.has_animation) {
        what = "libwebp anim";
        WebPAnimDecoderOptions o; WebPAnimDecoderOptionsInit(&o); o.color_mode = MODE_BGRA; o.use_threads = 0;
        WebPData d = { data, size }; WebPAnimDecoder *a = WebPAnimDecoderNew(&d, &o); WebPAnimInfo inf; WebPAnimDecoderGetInfo(a, &inf);
        uint8_t *buf; int ts; frames = 0; while (WebPAnimDecoderHasMoreFrames(a)) { if (!WebPAnimDecoderGetNext(a, &buf, &ts)) die("webp anim"); frames++; }
        ow = inf.canvas_width; oh = inf.canvas_height; WebPAnimDecoderDelete(a); return;
    }
    c.output.colorspace = MODE_BGRA; ow = c.input.width; oh = c.input.height;
    if (target) { oh = (int) ((double) oh * target / ow + .5); ow = target; c.options.use_scaling = 1; c.options.scaled_width = ow; c.options.scaled_height = oh; }
    if (WebPDecode(data, size, &c) != VP8_STATUS_OK) die("webp");
    WebPFreeDecBuffer(&c.output);
}

static avifCodecChoice choice = AVIF_CODEC_CHOICE_DAV1D;
static void avif(void) {
    avifDecoder *d = avifDecoderCreate(); d->maxThreads = 1; d->codecChoice = choice;
    what = choice == AVIF_CODEC_CHOICE_DAV1D ? "libavif+dav1d" : "libavif+libgav1";
    if (avifDecoderSetIOMemory(d, data, size) || avifDecoderParse(d)) die("avif parse");
    frames = 0;
    while (avifDecoderNextImage(d) == AVIF_RESULT_OK) {
        avifRGBImage rgb; avifRGBImageSetDefaults(&rgb, d->image); rgb.depth = 8; rgb.format = AVIF_RGB_FORMAT_BGRA; rgb.maxThreads = 1;
        avifRGBImageAllocatePixels(&rgb); if (avifImageYUVToRGB(d->image, &rgb)) die("avif rgb");
        ow = rgb.width; oh = rgb.height; avifRGBImageFreePixels(&rgb); frames++;
    }
    avifDecoderDestroy(d);
}

static void jxl(void) {
    what = "libjxl";
    JxlDecoder *d = JxlDecoderCreate(0); JxlDecoderSubscribeEvents(d, JXL_DEC_BASIC_INFO | JXL_DEC_FULL_IMAGE);
    JxlDecoderSetInput(d, data, size); JxlDecoderCloseInput(d);
    JxlPixelFormat f = { 4, JXL_TYPE_UINT8, JXL_NATIVE_ENDIAN, 0 }; unsigned char *out = 0;
    for (;;) {
        JxlDecoderStatus s = JxlDecoderProcessInput(d);
        if (s == JXL_DEC_BASIC_INFO) { JxlBasicInfo i; JxlDecoderGetBasicInfo(d, &i); ow = i.xsize; oh = i.ysize; }
        else if (s == JXL_DEC_NEED_IMAGE_OUT_BUFFER) { size_t n; JxlDecoderImageOutBufferSize(d, &f, &n); out = malloc(n); JxlDecoderSetImageOutBuffer(d, &f, out, n); }
        else if (s == JXL_DEC_FULL_IMAGE) continue;
        else if (s == JXL_DEC_SUCCESS) break;
        else die("jxl");
    }
    free(out); JxlDecoderDestroy(d);
}

static void heic(void) {
    what = "libheif+libde265";
    struct heif_context *c = heif_context_alloc(); heif_context_set_max_decoding_threads(c, 0);
    struct heif_error e = heif_context_read_from_memory_without_copy(c, data, size, 0); if (e.code) die(e.message);
    struct heif_image_handle *h; e = heif_context_get_primary_image_handle(c, &h); if (e.code) die(e.message);
    struct heif_image *im; struct heif_decoding_options *o = heif_decoding_options_alloc(); o->ignore_transformations = 1;
    e = heif_decode_image(h, &im, heif_colorspace_RGB, heif_chroma_interleaved_RGBA, o); if (e.code) die(e.message);
    ow = heif_image_get_width(im, heif_channel_interleaved); oh = heif_image_get_height(im, heif_channel_interleaved);
    heif_decoding_options_free(o); heif_image_release(im); heif_image_handle_release(h); heif_context_free(c);
}

static int cmp(const void *a, const void *b) { double x = *(double *) a, y = *(double *) b; return (x > y) - (x < y); }
int main(int n, char **a) {
    FILE *f = fopen(a[1], "rb"); if (!f) die("open"); fseek(f, 0, SEEK_END); size = ftell(f); rewind(f); data = malloc(size); if (fread(data, 1, size, f) != size) die("read"); fclose(f);
    target = n > 2 ? atoi(a[2]) : 0; double ms = n > 3 ? atof(a[3]) : 2000; if (n > 4 && !strcmp(a[4], "gav1")) choice = AVIF_CODEC_CHOICE_LIBGAV1;
    const char *x = strrchr(a[1], '.'); void (*fn)(void) = !strcmp(x, ".jpg") ? jpeg : !strcmp(x, ".png") ? png : !strcmp(x, ".webp") ? webp : !strcmp(x, ".avif") ? avif : !strcmp(x, ".jxl") ? jxl : heic;
    fn(); double t[4000]; int k = 0; double end = now() + ms;
    while ((now() < end || k < 7) && k < 4000) { double s = now(); fn(); t[k++] = now() - s; }
    qsort(t, k, sizeof(double), cmp);
    const char *name = strrchr(a[1], '/'); name = name ? name + 1 : a[1];
    printf("native\t%s\t%s\t%s\t%dx%d*%d\tn=%d\tmed=%.4f\tp10=%.4f\tp90=%.4f\tmin=%.4f\tmax=%.4f\n", what, target ? "w" : "full", name, ow, oh, frames, k, t[k / 2], t[k / 10], t[k * 9 / 10 < k ? k * 9 / 10 : k - 1], t[0], t[k - 1]);
    return 0;
}
