#!/bin/bash
# Builds the benchmark pictures from the downloaded masters. Usage: make-images.sh <bench dir>
# Masters: picsum.photos ids 1015 (A. Topolyanskiy), 1039 (A. Coelho), 1062 (M. Wiebe), all Unsplash licence;
# libjxl testdata flower.png (CC0). The masters are ~5000 px wide JPEGs, so scaling down hides their coding.
set -eu
B=$1; S=$B/downloads/photos-src; O=$B/images; T=$B/images/work; mkdir -p $T
unset _JAVA_OPTIONS JAVA_TOOL_OPTIONS || true
# Lossless masters: 4000x3000 and 1080x1350 crops.
convert $S/picsum-1015-full.jpg -strip -gravity center -crop 4444x3333+0+0 +repage -resize 4000x3000! $T/fjord12.ppm
convert $S/picsum-1039-full.jpg -strip -gravity center -crop 4448x3336+0+0 +repage -resize 4000x3000! $T/forest12.ppm
convert $S/picsum-1015-full.jpg -strip -gravity west   -crop 2666x3333+0+0 +repage -resize 1080x1350! $T/fjord.ppm
convert $S/picsum-1039-full.jpg -strip -gravity west   -crop 2669x3337+0+0 +repage -resize 1080x1350! $T/forest.ppm
convert $S/picsum-1062-full.jpg -strip -gravity center -crop 2666x3333+0+0 +repage -resize 1080x1350! $T/pug.ppm
for n in fjord forest pug; do
  cjpeg -quality 82 -sample 2x2 -optimize $T/$n.ppm > $O/$n-1080-base.jpg
  cjpeg -quality 82 -sample 2x2 -progressive $T/$n.ppm > $O/$n-1080-prog.jpg
done
for n in fjord12 forest12; do
  cjpeg -quality 92 -sample 2x2 -optimize $T/$n.ppm > $O/$n-base.jpg
  cjpeg -quality 92 -sample 2x2 -progressive $T/$n.ppm > $O/$n-prog.jpg
done
cjpeg -quality 92 -sample 1x1 -optimize $T/fjord.ppm > $O/fjord-1080-444.jpg
cjpeg -quality 92 -sample 2x2 -optimize -restart 1 $T/fjord12.ppm > $O/fjord12-rst.jpg
for n in fjord forest; do
  convert $T/$n.ppm $T/$n.png
  cwebp -quiet -q 80 $T/$n.png -o $O/$n-1080-lossy.webp
done
convert $T/fjord12.ppm $T/fjord12.png
cwebp -quiet -q 80 $T/fjord12.png -o $O/fjord12-lossy.webp
cwebp -quiet -lossless $T/fjord.png -o $O/fjord-1080-lossless.webp
# PNG: photo, screenshots, alpha
convert $T/fjord.ppm -define png:compression-level=9 PNG24:$O/fjord-1080.png
cp $S/libjxl-testdata/jxl/flower/flower_alpha.png $O/flower-alpha.png
convert $T/fjord12.ppm -resize 1000x750 $T/photo.jpg; convert $T/pug.ppm -resize 800x $T/photo2.jpg
sed "s#PHOTO2#$T/photo2.jpg#; s#PHOTO\"#$T/photo.jpg\"#" $B/harness/pages/desktop.html > $T/desktop.html
CH="google-chrome --headless=new --no-sandbox --disable-gpu --hide-scrollbars --allow-file-access-from-files"
$CH --force-device-scale-factor=3 --window-size=360,800 --screenshot=$O/screen-phone.png file://$B/harness/pages/feed.html >/dev/null 2>&1
$CH --force-device-scale-factor=1 --window-size=2560,1440 --screenshot=$O/screen-desktop.png file://$T/desktop.html >/dev/null 2>&1
cwebp -quiet -lossless $O/screen-phone.png -o $O/screen-phone-lossless.webp
# A UI illustration with soft alpha, 512x512
convert -size 512x512 xc:none -fill '#6750a4' -draw 'circle 256,256 256,40' -fill '#ffd54f' -draw 'roundrectangle 130,180 380,330 30,30' \( +clone -background black -shadow 60x12+0+10 \) +swap -background none -layers merge +repage -resize 512x512! PNG32:$O/icon-alpha.png
# AVIF
avifenc -s 6 -q 60 -y 420 -d 8 $T/fjord.png $O/fjord-1080.avif >/dev/null
avifenc -s 6 -q 60 -y 420 -d 8 $T/forest.png $O/forest-1080.avif >/dev/null
avifenc -s 6 -q 60 -y 420 -d 10 $T/fjord.png $O/fjord-1080-10bit.avif >/dev/null
avifenc -s 7 -q 60 -y 420 -d 8 -j 4 $T/fjord12.png $O/fjord12.avif >/dev/null
# JPEG XL
cjxl $T/fjord.png $O/fjord-1080-d1.jxl -d 1 >/dev/null 2>&1
cjxl $T/fjord.png $O/fjord-1080-lossless.jxl -d 0 >/dev/null 2>&1
cjxl $T/fjord12.png $O/fjord12-d1.jxl -d 1 >/dev/null 2>&1
cjxl $O/fjord-1080-base.jpg $O/fjord-1080-recompressed.jxl --lossless_jpeg=1 >/dev/null 2>&1
# HEIC
heif-enc -q 50 $T/fjord.png -o $O/fjord-1080.heic >/dev/null 2>&1
cp $B/downloads/heic-samples/samples/pug.heic $O/iphone.heic
# Animations: 480x270 at 15 fps, a slow pan and zoom over the forest photo (video-like content)
rm -rf $T/fr; mkdir -p $T/fr
ffmpeg -hide_banner -loglevel error -y -loop 1 -i $T/forest12.png -vf "x" -frames:v 1 /dev/null 2>/dev/null || true
convert $T/forest12.ppm -resize 1600x1200 $T/pan.png
ffmpeg -hide_banner -loglevel error -y -loop 1 -framerate 15 -i $T/pan.png -vf "crop=960:540:x='n*3':y='n*2',scale=480:270:flags=lanczos,format=rgb24" -frames:v 60 $T/fr/f%03d.png
ffmpeg -hide_banner -loglevel error -y -framerate 15 -i $T/fr/f%03d.png -vf "split[a][b];[a]palettegen=max_colors=256[p];[b][p]paletteuse=dither=bayer:bayer_scale=3" $O/pan-60f.gif
gifsicle -O3 --no-warnings $O/pan-60f.gif -o $O/pan-60f-opt.gif || true
ffmpeg -hide_banner -loglevel error -y -stream_loop 4 -framerate 15 -i $T/fr/f%03d.png -vf "split[a][b];[a]palettegen=max_colors=256[p];[b][p]paletteuse=dither=bayer:bayer_scale=3" $O/pan-300f.gif
img2webp -loop 0 -lossy -q 75 -d 66 $T/fr/f*.png -o $O/pan-60f.webp >/dev/null 2>&1
avifenc -s 8 -q 60 --fps 15 -y 420 $T/fr/f*.png $O/pan-60f.avif >/dev/null 2>&1 || echo "avif sequence failed"
file $O/*.* | sed "s#$O/##" | cut -c1-170
ls -la $O | awk '{print $5,$9}'
