#!/bin/bash
# Builds the small test videos used by ci/dltest.sh (needs ffmpeg). Output: ci/www/media/...
set -e
cd "$(dirname "$0")/www"
rm -rf media && mkdir -p media/hls_ts/low media/hls_ts/high media/hls_aes media/hls_fmp4
SRC="-f lavfi -i testsrc2=size=640x360:rate=25 -f lavfi -i sine=frequency=440:sample_rate=44100"
# direct mp4 (blob + network-capture tests)
ffmpeg -loglevel error -y $SRC -t 8 -c:v libx264 -preset veryfast -g 50 -keyint_min 50 -sc_threshold 0 -pix_fmt yuv420p -c:a aac -shortest -movflags +faststart media/clip.mp4
# HLS / MPEG-TS, master playlist with two variants (the 640x360 one must be picked)
ffmpeg -loglevel error -y $SRC -t 30 -vf scale=320:180 -c:v libx264 -preset veryfast -g 50 -keyint_min 50 -sc_threshold 0 -b:v 200k -pix_fmt yuv420p -c:a aac -b:a 64k -shortest \
  -f hls -hls_time 2 -hls_playlist_type vod -hls_segment_filename media/hls_ts/low/s%03d.ts media/hls_ts/low/index.m3u8
ffmpeg -loglevel error -y $SRC -t 30 -c:v libx264 -preset veryfast -g 50 -keyint_min 50 -sc_threshold 0 -b:v 900k -pix_fmt yuv420p -c:a aac -b:a 96k -shortest \
  -f hls -hls_time 2 -hls_playlist_type vod -hls_segment_filename media/hls_ts/high/s%03d.ts media/hls_ts/high/index.m3u8
cat > media/hls_ts/master.m3u8 <<M
#EXTM3U
#EXT-X-VERSION:3
#EXT-X-STREAM-INF:BANDWIDTH=300000,RESOLUTION=320x180,CODECS="avc1.64000d,mp4a.40.2"
low/index.m3u8
#EXT-X-STREAM-INF:BANDWIDTH=1100000,RESOLUTION=640x360,CODECS="avc1.64001e,mp4a.40.2"
high/index.m3u8
M
# HLS AES-128 (no IV attribute: IV = media sequence number)
head -c 16 /dev/urandom > media/hls_aes/k.key
printf 'k.key\nmedia/hls_aes/k.key\n' > media/hls_aes/keyinfo
ffmpeg -loglevel error -y $SRC -t 20 -c:v libx264 -preset veryfast -g 50 -keyint_min 50 -sc_threshold 0 -b:v 600k -pix_fmt yuv420p -c:a aac -shortest \
  -f hls -hls_time 2 -hls_playlist_type vod -hls_key_info_file media/hls_aes/keyinfo -hls_segment_filename media/hls_aes/e%03d.ts media/hls_aes/index.m3u8
rm media/hls_aes/keyinfo
# HLS fMP4 (EXT-X-MAP init segment)
ffmpeg -loglevel error -y $SRC -t 20 -c:v libx264 -preset veryfast -g 50 -keyint_min 50 -sc_threshold 0 -b:v 600k -pix_fmt yuv420p -c:a aac -shortest \
  -f hls -hls_time 2 -hls_playlist_type vod -hls_segment_type fmp4 -hls_fmp4_init_filename init.mp4 -hls_segment_filename media/hls_fmp4/f%03d.m4s media/hls_fmp4/index.m3u8
# AES-128 without IV attribute (IV = media sequence number, starting at 5), absolute key URI
mkdir -p media/hls_aes_seq
cp media/hls_aes/k.key media/hls_aes_seq/key.bin
K=$(od -An -tx1 media/hls_aes_seq/key.bin | tr -d ' \n')
{ echo '#EXTM3U'; echo '#EXT-X-VERSION:3'; echo '#EXT-X-TARGETDURATION:2'; echo '#EXT-X-MEDIA-SEQUENCE:5'; echo '#EXT-X-PLAYLIST-TYPE:VOD'
  echo '#EXT-X-KEY:METHOD=AES-128,URI="/media/hls_aes_seq/key.bin"'
  n=5; for f in media/hls_ts/low/s*.ts; do
    openssl aes-128-cbc -e -K $K -iv $(printf '%032x' $n) -in $f -out media/hls_aes_seq/q$n.ts
    echo '#EXTINF:2.0,'; echo "q$n.ts"; n=$((n+1)); done
  echo '#EXT-X-ENDLIST'; } > media/hls_aes_seq/index.m3u8
# single-file HLS with EXT-X-BYTERANGE
mkdir -p media/hls_br
ffmpeg -loglevel error -y $SRC -t 12 -c:v libx264 -preset veryfast -g 50 -keyint_min 50 -sc_threshold 0 -b:v 500k -pix_fmt yuv420p -c:a aac -shortest \
  -f hls -hls_time 2 -hls_playlist_type vod -hls_flags single_file media/hls_br/index.m3u8
ls -laR media | head -30
grep -c EXT-X-KEY media/hls_aes/index.m3u8; grep EXT-X-MAP media/hls_fmp4/index.m3u8
