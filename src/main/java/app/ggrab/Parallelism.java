package app.ggrab;

/** spotDL manages its own workers. For yt-dlp each part selects a distinct
 * sequence of playlist indices, starting at part and stepping by workers. */
record Parallelism(int workers, int part, int fragments) {
    static final int DEFAULT_JOBS = 4;
    static final int DEFAULT_FRAGMENTS = 4;

    static Parallelism defaults(Media media) {
        return new Parallelism(media.service() == Media.Service.SPOTIFY ? DEFAULT_JOBS : 1, 1, DEFAULT_FRAGMENTS);
    }
}
