val cmd = "-y -i \"${sourceVideo.absolutePath}\" -vf \"fps=15,scale=480:-1:flags=lanczos,split[s0][s1];[s0]palettegen[p];[s1][p]paletteuse\" \"${outputGif.absolutePath}\""
        FFmpeg.getInstance().execute(cmd)

        if (!outputGif.exists() || outputGif.length() == 0L) {
            throw IllegalStateException("Chuyển đổi GIF thất bại.")
        }
