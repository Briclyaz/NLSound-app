/*
 * acdb_probe.c — Native ARM64 ACDB container structural verifier & isolated
 * Qualcomm AudioReach vendor `libar-acdb.so` validator for NLSound.
 *
 * Packaged into the APK as `libacdb_probe.so` and executed in a separate child
 * process so vendor library faults/CFI traps can never crash NLSoundRootService.
 */

#include <dirent.h>
#include <dlfcn.h>
#include <errno.h>
#include <fcntl.h>
#include <inttypes.h>
#include <signal.h>
#include <stdint.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <sys/mman.h>
#include <sys/stat.h>
#include <unistd.h>

#define MAX_ACDB_FILE_BYTES (128U * 1024U * 1024U)
#define MAX_SAMPLE_GKVS 12
#define MAX_SAMPLE_CAL_PROBES 16
#define MAX_KV_PAIRS 32

/* Qualcomm AudioReach libar-acdb.so ABI constants & packed structures */
#define ACDB_CMD_GET_GRAPH                          0xACDB0001U
#define ACDB_CMD_GET_SUBGRAPH_DATA                  0xACDB0002U
#define ACDB_CMD_GET_SUBGRAPH_CONNECTIONS           0xACDB0003U
#define ACDB_CMD_GET_SUBGRAPH_CAL_DATA_NONPERSIST   0xACDB0004U
#define ACDB_CMD_GET_SUBGRAPH_CAL_DATA_PERSIST      0xACDB0005U

#define AR_EOK        0
#define AR_EFAILED    1
#define AR_EBADPARAM  2
#define AR_ENOTEXIST  0x13

typedef struct {
    uint32_t file_name_len;
    char file_name[256];
} acdb_path_256_t;

typedef struct {
    uint32_t num_files;
    acdb_path_256_t files[2];
} acdb_init_files_t;

typedef struct __attribute__((packed)) {
    uint32_t key;
    uint32_t value;
} acdb_kv_pair_t;

typedef struct __attribute__((packed)) {
    uint32_t num_keys;
    acdb_kv_pair_t *kvs;
} acdb_key_vector_t; /* 12 bytes packed */

typedef struct {
    uint32_t num_subgraphs;
    uint32_t size;
    void *sg_conn_list;
} acdb_get_graph_rsp_t; /* 16 bytes */

typedef struct __attribute__((packed)) {
    uint32_t num_subgraphs;
    uint32_t *subgraph_ids;
    acdb_key_vector_t ckv_prior;
    acdb_key_vector_t ckv_new;
} acdb_sg_cal_req_t; /* 36 bytes (0x24) packed */

typedef struct __attribute__((packed)) {
    uint32_t size;
    void *buf;
} acdb_blob_rsp_t; /* 12 bytes (0x0C) packed */

typedef struct __attribute__((packed)) {
    uint32_t num_sg_ids;
    uint32_t cal_data_size;
    void *cal_data;
} acdb_sg_persist_cal_rsp_t; /* 16 bytes packed (AcdbSgIdPersistCalData) */

static char g_temp_staged_path[256] = {0};
static volatile sig_atomic_t g_vendor_in_progress = 0;

static void write_all_raw(int fd, const char *s) {
    if (!s) return;
    size_t len = 0;
    while (s[len] != '\0') len++;
    size_t off = 0;
    while (off < len) {
        ssize_t n = write(fd, s + off, len - off);
        if (n <= 0) break;
        off += (size_t)n;
    }
}

static void vendor_crash_signal_handler(int sig) {
    if (g_temp_staged_path[0] != '\0') {
        unlink(g_temp_staged_path);
        g_temp_staged_path[0] = '\0';
    }
    const char *sig_name = "UNKNOWN";
    switch (sig) {
        case SIGSEGV: sig_name = "SIGSEGV"; break;
        case SIGBUS:  sig_name = "SIGBUS"; break;
        case SIGILL:  sig_name = "SIGILL"; break;
        case SIGABRT: sig_name = "SIGABRT"; break;
        case SIGFPE:  sig_name = "SIGFPE"; break;
        default: break;
    }
    write_all_raw(STDOUT_FILENO,
        "{\"ok\":false,\"generation\":\"AUDIO_REACH\",\"structuralOk\":true,"
        "\"vendorLibAvailable\":true,\"vendorLibVerified\":false,"
        "\"engine\":\"libar-acdb.so\",\"error\":\"Vendor libar-acdb.so crashed with signal ");
    write_all_raw(STDOUT_FILENO, sig_name);
    write_all_raw(STDOUT_FILENO, "\"}\n");
    _exit(128 + (sig & 0x7f));
}

static void install_vendor_crash_handlers(void) {
    struct sigaction sa;
    memset(&sa, 0, sizeof(sa));
    sa.sa_handler = vendor_crash_signal_handler;
    sigemptyset(&sa.sa_mask);
    sa.sa_flags = SA_RESETHAND;
    sigaction(SIGSEGV, &sa, NULL);
    sigaction(SIGBUS, &sa, NULL);
    sigaction(SIGILL, &sa, NULL);
    sigaction(SIGABRT, &sa, NULL);
    sigaction(SIGFPE, &sa, NULL);
}

typedef int32_t (*fn_acdb_init_t)(const acdb_init_files_t *files, const acdb_path_256_t *delta_dir);
typedef int32_t (*fn_acdb_deinit_t)(void);
typedef int32_t (*fn_acdb_ioctl_t)(
    uint32_t cmd_id,
    const void *cmd_struct,
    uint32_t cmd_struct_size,
    void *rsp_struct,
    uint32_t rsp_struct_size
);

typedef struct {
    char tag[9];
    uint32_t header_off;
    uint32_t payload_off;
    uint32_t payload_size;
} chunk_slice_t;

typedef struct {
    uint32_t num_keys;
    acdb_kv_pair_t kvs[MAX_KV_PAIRS];
} sample_gkv_t;

typedef struct {
    uint32_t subgraph_id;
    uint32_t max_pool_off;
    uint32_t num_keys;
    acdb_kv_pair_t ckv[MAX_KV_PAIRS];
} sample_cal_probe_t;

typedef struct {
    int ok;
    const char *generation;
    int structural_ok;
    int vendor_lib_available;
    int vendor_lib_verified;
    char engine[256];
    uint32_t file_size;
    uint32_t chunk_count;
    uint32_t graph_count;
    uint32_t subgraph_count;
    uint32_t checked_pool_refs;
    uint32_t ioctl_graphs_queried;
    uint32_t ioctl_graphs_succeeded;
    uint32_t ioctl_cal_queried;
    uint32_t ioctl_cal_succeeded;
    int32_t acdb_init_rc;
    char vendor_load_note[256];
    char error[320];
} verify_report_t;

static uint32_t rd_u32_le(const uint8_t *p) {
    return (uint32_t)p[0] |
           ((uint32_t)p[1] << 8) |
           ((uint32_t)p[2] << 16) |
           ((uint32_t)p[3] << 24);
}

static void json_print_escaped(const char *s) {
    putchar('"');
    if (s) {
        for (const unsigned char *p = (const unsigned char *)s; *p != '\0'; p++) {
            unsigned char c = *p;
            if (c == '"' || c == '\\') {
                putchar('\\');
                putchar((int)c);
            } else if (c == '\n') {
                fputs("\\n", stdout);
            } else if (c == '\r') {
                fputs("\\r", stdout);
            } else if (c == '\t') {
                fputs("\\t", stdout);
            } else if (c < 0x20) {
                printf("\\u%04x", (unsigned int)c);
            } else {
                putchar((int)c);
            }
        }
    }
    putchar('"');
}

static void print_report_json(const verify_report_t *r) {
    fputs("{\"ok\":", stdout);
    fputs(r->ok ? "true" : "false", stdout);
    fputs(",\"generation\":", stdout);
    json_print_escaped(r->generation ? r->generation : "UNKNOWN");
    fputs(",\"structuralOk\":", stdout);
    fputs(r->structural_ok ? "true" : "false", stdout);
    fputs(",\"vendorLibAvailable\":", stdout);
    fputs(r->vendor_lib_available ? "true" : "false", stdout);
    fputs(",\"vendorLibVerified\":", stdout);
    fputs(r->vendor_lib_verified ? "true" : "false", stdout);
    fputs(",\"engine\":", stdout);
    json_print_escaped(r->engine);
    printf(",\"fileSize\":%" PRIu32, r->file_size);
    printf(",\"chunkCount\":%" PRIu32, r->chunk_count);
    printf(",\"graphCount\":%" PRIu32, r->graph_count);
    printf(",\"subgraphCount\":%" PRIu32, r->subgraph_count);
    printf(",\"checkedPoolRefs\":%" PRIu32, r->checked_pool_refs);
    printf(",\"ioctlGraphsQueried\":%" PRIu32, r->ioctl_graphs_queried);
    printf(",\"ioctlGraphsSucceeded\":%" PRIu32, r->ioctl_graphs_succeeded);
    printf(",\"ioctlCalQueried\":%" PRIu32, r->ioctl_cal_queried);
    printf(",\"ioctlCalSucceeded\":%" PRIu32, r->ioctl_cal_succeeded);
    printf(",\"acdbInitRc\":%" PRId32, r->acdb_init_rc);
    fputs(",\"vendorLoadNote\":", stdout);
    json_print_escaped(r->vendor_load_note);
    fputs(",\"error\":", stdout);
    json_print_escaped(r->error);
    fputs("}\n", stdout);
    fflush(stdout);
}

static int file_exists(const char *path) {
    struct stat st;
    return path && path[0] != '\0' && stat(path, &st) == 0 && S_ISREG(st.st_mode);
}

static int dir_exists(const char *path) {
    struct stat st;
    return path && path[0] != '\0' && stat(path, &st) == 0 && S_ISDIR(st.st_mode);
}

static const char *discover_vendor_acdb_lib(const char *explicit_lib) {
    if (explicit_lib && explicit_lib[0] != '\0') {
        return file_exists(explicit_lib) ? explicit_lib : NULL;
    }
    static const char *const kCandidates[] = {
        "/odm/lib64/libar-acdb.so",
        "/vendor/lib64/libar-acdb.so",
        "/system/vendor/lib64/libar-acdb.so",
    };
    for (size_t i = 0; i < sizeof(kCandidates) / sizeof(kCandidates[0]); i++) {
        if (file_exists(kCandidates[i])) return kCandidates[i];
    }
    return NULL;
}

static void append_colon_path(char *buf, size_t cap, const char *dir) {
    if (!dir || !dir_exists(dir)) return;
    size_t cur = strlen(buf);
    size_t dlen = strlen(dir);
    if (cur + dlen + 2 >= cap) return;
    if (cur > 0) {
        buf[cur++] = ':';
        buf[cur] = '\0';
    }
    memcpy(buf + cur, dir, dlen + 1);
}

/*
 * Bionic linker64 evaluates LD_LIBRARY_PATH only at process startup (for UID 0).
 * Vendor libar-acdb.so depends on vendor liblx-osal.so and VNDK libc++.so
 * (e.g. /apex/com.android.vndk.v33/lib64/libc++.so). If launched without those
 * paths in LD_LIBRARY_PATH, re-exec once with dynamically discovered vendor/VNDK dirs
 * (excluding any Termux usr/lib paths that could shadow Android Bionic/VNDK libc++).
 */
static void maybe_reexec_with_vendor_ld_path(int argc, char **argv, const char *lib_path) {
    (void)argc;
    if (!lib_path) return;
    if (getenv("NLSOUND_ACDB_LD_READY") != NULL) return;

    char ld_buf[2048];
    ld_buf[0] = '\0';

    append_colon_path(ld_buf, sizeof(ld_buf), "/odm/lib64");
    append_colon_path(ld_buf, sizeof(ld_buf), "/odm/lib64/hw");
    append_colon_path(ld_buf, sizeof(ld_buf), "/vendor/lib64");
    append_colon_path(ld_buf, sizeof(ld_buf), "/vendor/lib64/hw");
    append_colon_path(ld_buf, sizeof(ld_buf), "/vendor/lib64/vndk");
    append_colon_path(ld_buf, sizeof(ld_buf), "/vendor/lib64/vndk-sp");
    append_colon_path(ld_buf, sizeof(ld_buf), "/system_ext/lib64");
    append_colon_path(ld_buf, sizeof(ld_buf), "/system/lib64");

    DIR *apex = opendir("/apex");
    if (apex) {
        struct dirent *de;
        /* Pass 1: canonical com.android.vndk.vXX without '@' version suffix (fallback after /system/lib64) */
        while ((de = readdir(apex)) != NULL) {
            if (strncmp(de->d_name, "com.android.vndk.v", 18) == 0 && strchr(de->d_name, '@') == NULL) {
                char vndk_lib[512];
                snprintf(vndk_lib, sizeof(vndk_lib), "/apex/%s/lib64", de->d_name);
                append_colon_path(ld_buf, sizeof(ld_buf), vndk_lib);
            }
        }
        rewinddir(apex);
        /* Pass 2: fallback '@'-suffixed VNDK mounts */
        while ((de = readdir(apex)) != NULL) {
            if (strncmp(de->d_name, "com.android.vndk.v", 18) == 0 && strchr(de->d_name, '@') != NULL) {
                char vndk_lib[512];
                snprintf(vndk_lib, sizeof(vndk_lib), "/apex/%s/lib64", de->d_name);
                append_colon_path(ld_buf, sizeof(ld_buf), vndk_lib);
            }
        }
        closedir(apex);
    }

    setenv("NLSOUND_ACDB_LD_READY", "1", 1);
    unsetenv("LD_PRELOAD");
    if (ld_buf[0] != '\0') {
        const char *cur_ld = getenv("LD_LIBRARY_PATH");
        if (!cur_ld || strcmp(cur_ld, ld_buf) != 0) {
            setenv("LD_LIBRARY_PATH", ld_buf, 1);
            execv("/proc/self/exe", argv);
        }
    }
}

typedef struct {
    uint8_t *data;
    uint32_t size;
    int is_mmap;
} mapped_file_t;

static void release_mapped_file(mapped_file_t *mf) {
    if (!mf || !mf->data) return;
    if (mf->is_mmap) {
        munmap(mf->data, mf->size);
    } else {
        free(mf->data);
    }
    mf->data = NULL;
    mf->size = 0;
    mf->is_mmap = 0;
}

static int map_entire_file(const char *path, mapped_file_t *out, char *err, size_t err_cap) {
    memset(out, 0, sizeof(*out));
    int fd = open(path, O_RDONLY);
    if (fd < 0) {
        snprintf(err, err_cap, "Cannot open '%s': %s", path, strerror(errno));
        return 0;
    }
    struct stat st;
    if (fstat(fd, &st) != 0) {
        snprintf(err, err_cap, "fstat failed on '%s': %s", path, strerror(errno));
        close(fd);
        return 0;
    }
    if (st.st_size <= 0) {
        snprintf(err, err_cap, "Empty ACDB file (0 bytes)");
        close(fd);
        return 0;
    }
    if ((uint64_t)st.st_size > (uint64_t)MAX_ACDB_FILE_BYTES) {
        snprintf(err, err_cap, "File exceeds 128 MiB safety limit (%" PRId64 " bytes)", (int64_t)st.st_size);
        close(fd);
        return 0;
    }
    uint32_t sz = (uint32_t)st.st_size;
    void *mapped = mmap(NULL, sz, PROT_READ, MAP_PRIVATE, fd, 0);
    if (mapped != MAP_FAILED) {
        close(fd);
        out->data = (uint8_t *)mapped;
        out->size = sz;
        out->is_mmap = 1;
        return 1;
    }
    uint8_t *buf = (uint8_t *)malloc(sz);
    if (!buf) {
        snprintf(err, err_cap, "Out of memory allocating %" PRIu32 " bytes", sz);
        close(fd);
        return 0;
    }
    uint32_t got = 0;
    while (got < sz) {
        ssize_t n = read(fd, buf + got, sz - got);
        if (n < 0) {
            if (errno == EINTR) continue;
            snprintf(err, err_cap, "Read error at offset %" PRIu32 ": %s", got, strerror(errno));
            free(buf);
            close(fd);
            return 0;
        }
        if (n == 0) break;
        got += (uint32_t)n;
    }
    close(fd);
    if (got != sz) {
        snprintf(err, err_cap, "Short read (%" PRIu32 " / %" PRIu32 " bytes)", got, sz);
        free(buf);
        return 0;
    }
    out->data = buf;
    out->size = sz;
    out->is_mmap = 0;
    return 1;
}

static const chunk_slice_t *find_chunk(const chunk_slice_t *chunks, uint32_t count, const char *trimmed_tag) {
    for (uint32_t i = 0; i < count; i++) {
        char tmp[9];
        strncpy(tmp, chunks[i].tag, sizeof(tmp));
        tmp[8] = '\0';
        size_t len = strlen(tmp);
        while (len > 0 && tmp[len - 1] == ' ') tmp[--len] = '\0';
        if (strcmp(tmp, trimmed_tag) == 0) return &chunks[i];
    }
    return NULL;
}

static int check_pool_blob(
    const uint8_t *buf,
    const chunk_slice_t *pool,
    uint32_t rel_off,
    const char *ctx_name,
    uint32_t *checked_refs,
    char *err,
    size_t err_cap
) {
    if ((uint64_t)rel_off + 4ULL > (uint64_t)pool->payload_size) {
        snprintf(
            err,
            err_cap,
            "%s pool offset %" PRIu32 " exceeds %s payloadSize %" PRIu32,
            ctx_name,
            rel_off,
            pool->tag,
            pool->payload_size
        );
        return 0;
    }
    uint32_t blob_sz = rd_u32_le(buf + pool->payload_off + rel_off);
    if ((uint64_t)rel_off + 4ULL + (uint64_t)blob_sz > (uint64_t)pool->payload_size) {
        snprintf(
            err,
            err_cap,
            "%s pool blob at %" PRIu32 " (size=%" PRIu32 ") overflows %s (%" PRIu32 ")",
            ctx_name,
            rel_off,
            blob_sz,
            pool->tag,
            pool->payload_size
        );
        return 0;
    }
    (*checked_refs)++;
    return 1;
}

static int check_def_dot_pair_ex(
    const uint8_t *buf,
    const chunk_slice_t *def_c,
    uint32_t odef,
    uint32_t def_entry_bytes,
    const chunk_slice_t *dot_c,
    uint32_t odot,
    const chunk_slice_t *pool_c,
    const char *domain_label,
    uint32_t *checked_refs,
    uint32_t *out_max_pool_off,
    char *err,
    size_t err_cap
) {
    if ((uint64_t)odef + 4ULL > (uint64_t)def_c->payload_size ||
        (uint64_t)odot + 4ULL > (uint64_t)dot_c->payload_size) {
        snprintf(err, err_cap, "%s DEF/DOT offset out of range (odef=%" PRIu32 ", odot=%" PRIu32 ")", domain_label, odef, odot);
        return 0;
    }
    uint32_t n_def = rd_u32_le(buf + def_c->payload_off + odef);
    uint32_t n_dot = rd_u32_le(buf + dot_c->payload_off + odot);
    if ((uint64_t)odef + 4ULL + (uint64_t)n_def * (uint64_t)def_entry_bytes > (uint64_t)def_c->payload_size) {
        snprintf(err, err_cap, "%s DEF table entry count %" PRIu32 " overflows %s", domain_label, n_def, def_c->tag);
        return 0;
    }
    if ((uint64_t)odot + 4ULL + (uint64_t)n_dot * 4ULL > (uint64_t)dot_c->payload_size) {
        snprintf(err, err_cap, "%s DOT table entry count %" PRIu32 " overflows %s", domain_label, n_dot, dot_c->tag);
        return 0;
    }
    uint32_t max_off = 0;
    for (uint32_t i = 0; i < n_dot; i++) {
        uint32_t poff = rd_u32_le(buf + dot_c->payload_off + odot + 4U + i * 4U);
        if (!check_pool_blob(buf, pool_c, poff, domain_label, checked_refs, err, err_cap)) {
            return 0;
        }
        if (poff > max_off) max_off = poff;
    }
    if (out_max_pool_off) *out_max_pool_off = max_off;
    return 1;
}

static int check_def_dot_pair(
    const uint8_t *buf,
    const chunk_slice_t *def_c,
    uint32_t odef,
    const chunk_slice_t *dot_c,
    uint32_t odot,
    const chunk_slice_t *pool_c,
    const char *domain_label,
    uint32_t *checked_refs,
    uint32_t *out_max_pool_off,
    char *err,
    size_t err_cap
) {
    return check_def_dot_pair_ex(buf, def_c, odef, 8U, dot_c, odot, pool_c, domain_label, checked_refs, out_max_pool_off, err, err_cap);
}

static void record_cal_probe_candidate(
    sample_cal_probe_t *probes,
    uint32_t *probe_count,
    uint32_t sg_id,
    uint32_t nk,
    const uint32_t *keys,
    const uint8_t *val_bytes,
    uint32_t max_pool_off
) {
    if (nk > MAX_KV_PAIRS) return;
    for (uint32_t i = 0; i < *probe_count; i++) {
        if (probes[i].subgraph_id == sg_id && probes[i].num_keys == nk) {
            int same = 1;
            for (uint32_t k = 0; k < nk; k++) {
                if (probes[i].ckv[k].key != keys[k] ||
                    probes[i].ckv[k].value != rd_u32_le(val_bytes + k * 4U)) {
                    same = 0;
                    break;
                }
            }
            if (same) {
                if (max_pool_off > probes[i].max_pool_off) probes[i].max_pool_off = max_pool_off;
                return;
            }
        }
    }

    sample_cal_probe_t cand;
    memset(&cand, 0, sizeof(cand));
    cand.subgraph_id = sg_id;
    cand.max_pool_off = max_pool_off;
    cand.num_keys = nk;
    for (uint32_t k = 0; k < nk; k++) {
        cand.ckv[k].key = keys[k];
        cand.ckv[k].value = rd_u32_le(val_bytes + k * 4U);
    }

    if (*probe_count < MAX_SAMPLE_CAL_PROBES) {
        probes[(*probe_count)++] = cand;
        return;
    }

    /* Keep first 8 probes fixed; maintain top-8 highest max_pool_off in slots 8..15
     * so newly appended CoW blobs at the tail of POOL are always tested through libar-acdb.so! */
    uint32_t min_idx = 8;
    uint32_t min_off = probes[8].max_pool_off;
    for (uint32_t i = 9; i < MAX_SAMPLE_CAL_PROBES; i++) {
        if (probes[i].max_pool_off < min_off) {
            min_off = probes[i].max_pool_off;
            min_idx = i;
        }
    }
    if (max_pool_off > min_off) {
        probes[min_idx] = cand;
    }
}

static int verify_audioreach_structure(
    const uint8_t *buf,
    uint32_t file_size,
    verify_report_t *rep,
    sample_gkv_t *out_gkvs,
    uint32_t *out_gkv_count,
    sample_cal_probe_t *out_cal_probes,
    uint32_t *out_cal_probe_count
) {
    rep->generation = "AUDIO_REACH";
    if (file_size < 12U) {
        snprintf(rep->error, sizeof(rep->error), "AudioReach file too small (%" PRIu32 " < 12)", file_size);
        return 0;
    }
    uint32_t pad = rd_u32_le(buf + 4);
    uint32_t decl_len = rd_u32_le(buf + 8);
    if (pad != 0U) {
        snprintf(rep->error, sizeof(rep->error), "Non-zero AudioReach header pad (0x%08" PRIx32 ")", pad);
        return 0;
    }
    if (12ULL + (uint64_t)decl_len != (uint64_t)file_size) {
        snprintf(
            rep->error,
            sizeof(rep->error),
            "AudioReach declaredDataLength mismatch (12 + %" PRIu32 " != %" PRIu32 ")",
            decl_len,
            file_size
        );
        return 0;
    }

    chunk_slice_t chunks[128];
    uint32_t n_chunks = 0;
    uint32_t off = 12U;
    while (off < file_size) {
        if ((uint64_t)off + 8ULL > (uint64_t)file_size) {
            snprintf(rep->error, sizeof(rep->error), "Truncated chunk header at 0x%" PRIx32, off);
            return 0;
        }
        if (n_chunks >= 128U) {
            snprintf(rep->error, sizeof(rep->error), "Too many chunks (>128)");
            return 0;
        }
        for (int i = 0; i < 4; i++) {
            uint8_t c = buf[off + (uint32_t)i];
            if (c < 32U || c > 126U) {
                snprintf(rep->error, sizeof(rep->error), "Non-ASCII chunk tag at 0x%" PRIx32, off);
                return 0;
            }
            chunks[n_chunks].tag[i] = (char)c;
        }
        chunks[n_chunks].tag[4] = '\0';
        uint32_t csz = rd_u32_le(buf + off + 4U);
        if ((uint64_t)off + 8ULL + (uint64_t)csz > (uint64_t)file_size) {
            snprintf(rep->error, sizeof(rep->error), "Chunk '%s' overflows file (size=%" PRIu32 ")", chunks[n_chunks].tag, csz);
            return 0;
        }
        chunks[n_chunks].header_off = off;
        chunks[n_chunks].payload_off = off + 8U;
        chunks[n_chunks].payload_size = csz;
        n_chunks++;
        off += 8U + csz;
    }
    rep->chunk_count = n_chunks;

    const chunk_slice_t *head = find_chunk(chunks, n_chunks, "HEAD");
    const chunk_slice_t *pool = find_chunk(chunks, n_chunks, "POOL");
    if (!head || head->payload_size < 32U) {
        snprintf(rep->error, sizeof(rep->error), "Missing or malformed HEAD chunk");
        return 0;
    }
    if (!pool) {
        snprintf(rep->error, sizeof(rep->error), "Missing required POOL chunk");
        return 0;
    }

    /* SGIT */
    const chunk_slice_t *sgit = find_chunk(chunks, n_chunks, "SGIT");
    if (sgit && sgit->payload_size >= 4U) {
        uint32_t nsg = rd_u32_le(buf + sgit->payload_off);
        uint32_t pos = sgit->payload_off + 4U;
        uint32_t end = sgit->payload_off + sgit->payload_size;
        uint32_t parsed = 0;
        while (parsed < nsg) {
            if ((uint64_t)pos + 12ULL > (uint64_t)end) {
                snprintf(rep->error, sizeof(rep->error), "Truncated SGIT subgraph header at index %" PRIu32, parsed);
                return 0;
            }
            uint32_t blk_sz = rd_u32_le(buf + pos + 8U);
            if (blk_sz < 8U || (uint64_t)pos + 12ULL + (uint64_t)blk_sz > (uint64_t)end) {
                snprintf(rep->error, sizeof(rep->error), "Invalid SGIT block size %" PRIu32 " at index %" PRIu32, blk_sz, parsed);
                return 0;
            }
            pos += 12U + blk_sz;
            parsed++;
        }
        rep->subgraph_count = parsed;
    }

    /* GKVT + GKVL */
    const chunk_slice_t *gkvt = find_chunk(chunks, n_chunks, "GKVT");
    const chunk_slice_t *gkvl = find_chunk(chunks, n_chunks, "GKVL");
    if (gkvt && gkvl && gkvt->payload_size >= 4U) {
        uint32_t num_tables = rd_u32_le(buf + gkvt->payload_off);
        uint32_t pos = gkvt->payload_off + 4U;
        uint32_t kt_end = gkvt->payload_off + gkvt->payload_size;
        for (uint32_t t = 0; t < num_tables; t++) {
            if ((uint64_t)pos + 8ULL > (uint64_t)kt_end) {
                snprintf(rep->error, sizeof(rep->error), "Truncated GKVT table %" PRIu32, t);
                return 0;
            }
            uint32_t nk = rd_u32_le(buf + pos);
            uint32_t ne = rd_u32_le(buf + pos + 4U);
            pos += 8U;
            if (nk > 64U || (uint64_t)pos + (uint64_t)ne * ((uint64_t)nk * 4ULL + 4ULL) > (uint64_t)kt_end) {
                snprintf(rep->error, sizeof(rep->error), "Corrupted GKVT entry bounds in table %" PRIu32, t);
                return 0;
            }
            uint32_t kt_stride = nk * 4U + 4U;
            for (uint32_t e = 0; e < ne; e++) {
                const uint8_t *kptr = buf + pos;
                uint32_t lut_off = rd_u32_le(buf + pos + nk * 4U);
                pos += kt_stride;
                if ((uint64_t)lut_off + 8ULL > (uint64_t)gkvl->payload_size) {
                    snprintf(rep->error, sizeof(rep->error), "GKVL lutOff %" PRIu32 " out of bounds", lut_off);
                    return 0;
                }
                uint32_t lpos = gkvl->payload_off + lut_off;
                uint32_t lk = rd_u32_le(buf + lpos);
                uint32_t ln = rd_u32_le(buf + lpos + 4U);
                uint32_t rstride = lk * 4U + 8U;
                if (lk != nk || (uint64_t)lut_off + 8ULL + (uint64_t)ln * (uint64_t)rstride > (uint64_t)gkvl->payload_size) {
                    snprintf(rep->error, sizeof(rep->error), "GKVL row table overflow at lutOff %" PRIu32, lut_off);
                    return 0;
                }
                uint32_t rpos = lpos + 8U;
                for (uint32_t r = 0; r < ln; r++) {
                    uint32_t sg_poff = rd_u32_le(buf + rpos + nk * 4U);
                    uint32_t dt_poff = rd_u32_le(buf + rpos + nk * 4U + 4U);
                    if (!check_pool_blob(buf, pool, sg_poff, "GKVL.sgPoolOff", &rep->checked_pool_refs, rep->error, sizeof(rep->error)) ||
                        !check_pool_blob(buf, pool, dt_poff, "GKVL.dataPoolOff", &rep->checked_pool_refs, rep->error, sizeof(rep->error))) {
                        return 0;
                    }
                    if (nk > 0U && nk <= MAX_KV_PAIRS && *out_gkv_count < MAX_SAMPLE_GKVS) {
                        sample_gkv_t *dst = &out_gkvs[(*out_gkv_count)++];
                        dst->num_keys = nk;
                        for (uint32_t k = 0; k < nk; k++) {
                            dst->kvs[k].key = rd_u32_le(kptr + k * 4U);
                            dst->kvs[k].value = rd_u32_le(buf + rpos + k * 4U);
                        }
                    }
                    rep->graph_count++;
                    rpos += rstride;
                }
            }
        }
    }

    /* CSLU -> CAKT -> CDLU -> CDDE -> CDDO */
    const chunk_slice_t *cslu = find_chunk(chunks, n_chunks, "CSLU");
    const chunk_slice_t *cakt = find_chunk(chunks, n_chunks, "CAKT");
    const chunk_slice_t *cdlu = find_chunk(chunks, n_chunks, "CDLU");
    const chunk_slice_t *cdde = find_chunk(chunks, n_chunks, "CDDE");
    const chunk_slice_t *cddo = find_chunk(chunks, n_chunks, "CDDO");
    if (cslu && cakt && cdlu && cdde && cddo && cslu->payload_size >= 4U) {
        uint32_t nsg = rd_u32_le(buf + cslu->payload_off);
        uint32_t p = cslu->payload_off + 4U;
        uint32_t cslu_end = cslu->payload_off + cslu->payload_size;
        for (uint32_t s = 0; s < nsg; s++) {
            if ((uint64_t)p + 8ULL > (uint64_t)cslu_end) {
                snprintf(rep->error, sizeof(rep->error), "Truncated CSLU entry %" PRIu32, s);
                return 0;
            }
            uint32_t sg_id = rd_u32_le(buf + p);
            uint32_t nent = rd_u32_le(buf + p + 4U);
            p += 8U;
            if ((uint64_t)p + (uint64_t)nent * 8ULL > (uint64_t)cslu_end) {
                snprintf(rep->error, sizeof(rep->error), "CSLU nent overflow for sg 0x%" PRIx32, sg_id);
                return 0;
            }
            for (uint32_t e = 0; e < nent; e++) {
                uint32_t okt = rd_u32_le(buf + p);
                uint32_t olut = rd_u32_le(buf + p + 4U);
                p += 8U;
                if ((uint64_t)okt + 4ULL > (uint64_t)cakt->payload_size) {
                    snprintf(rep->error, sizeof(rep->error), "CAKT okt %" PRIu32 " out of bounds", okt);
                    return 0;
                }
                uint32_t nk = rd_u32_le(buf + cakt->payload_off + okt);
                if (nk > 64U || (uint64_t)okt + 4ULL + (uint64_t)nk * 4ULL > (uint64_t)cakt->payload_size) {
                    snprintf(rep->error, sizeof(rep->error), "CAKT key list overflow at okt %" PRIu32, okt);
                    return 0;
                }
                uint32_t keys[64];
                for (uint32_t k = 0; k < nk; k++) {
                    keys[k] = rd_u32_le(buf + cakt->payload_off + okt + 4U + k * 4U);
                }

                if ((uint64_t)olut + 8ULL > (uint64_t)cdlu->payload_size) {
                    snprintf(rep->error, sizeof(rep->error), "CDLU olut %" PRIu32 " out of bounds", olut);
                    return 0;
                }
                uint32_t lpos = cdlu->payload_off + olut;
                uint32_t lk = rd_u32_le(buf + lpos);
                uint32_t ln = rd_u32_le(buf + lpos + 4U);
                uint32_t rstride = lk * 4U + 12U;
                if (lk != nk || (uint64_t)olut + 8ULL + (uint64_t)ln * (uint64_t)rstride > (uint64_t)cdlu->payload_size) {
                    snprintf(rep->error, sizeof(rep->error), "CDLU row table overflow at olut %" PRIu32, olut);
                    return 0;
                }
                uint32_t rpos = lpos + 8U;
                for (uint32_t r = 0; r < ln; r++) {
                    uint32_t odef = rd_u32_le(buf + rpos + nk * 4U);
                    uint32_t odot = rd_u32_le(buf + rpos + nk * 4U + 4U);
                    uint32_t odot2 = rd_u32_le(buf + rpos + nk * 4U + 8U);
                    uint32_t max_poff = 0;
                    if (!check_pool_blob(buf, pool, odot2, "CDLU.odot2", &rep->checked_pool_refs, rep->error, sizeof(rep->error)) ||
                        !check_def_dot_pair(buf, cdde, odef, cddo, odot, pool, "CDDE/CDDO", &rep->checked_pool_refs, &max_poff, rep->error, sizeof(rep->error))) {
                        return 0;
                    }
                    record_cal_probe_candidate(out_cal_probes, out_cal_probe_count, sg_id, nk, keys, buf + rpos, max_poff);
                    rpos += rstride;
                }
            }
        }
    }

    /* SCLU -> SCDE -> SCDO */
    const chunk_slice_t *sclu = find_chunk(chunks, n_chunks, "SCLU");
    const chunk_slice_t *scde = find_chunk(chunks, n_chunks, "SCDE");
    const chunk_slice_t *scdo = find_chunk(chunks, n_chunks, "SCDO");
    if (sclu && scde && scdo && sclu->payload_size >= 4U) {
        uint32_t n = rd_u32_le(buf + sclu->payload_off);
        if (4ULL + (uint64_t)n * 16ULL > (uint64_t)sclu->payload_size) {
            snprintf(rep->error, sizeof(rep->error), "SCLU entry count %" PRIu32 " overflows chunk", n);
            return 0;
        }
        uint32_t p = sclu->payload_off + 4U;
        for (uint32_t i = 0; i < n; i++) {
            uint32_t odef = rd_u32_le(buf + p + 8U);
            uint32_t odot = rd_u32_le(buf + p + 12U);
            p += 16U;
            if (!check_def_dot_pair(buf, scde, odef, scdo, odot, pool, "SCDE/SCDO", &rep->checked_pool_refs, NULL, rep->error, sizeof(rep->error))) {
                return 0;
            }
        }
    }

    /* MTKT -> MTLU -> MTDE -> MTDO */
    const chunk_slice_t *mtkt = find_chunk(chunks, n_chunks, "MTKT");
    const chunk_slice_t *mtlu = find_chunk(chunks, n_chunks, "MTLU");
    const chunk_slice_t *mtde = find_chunk(chunks, n_chunks, "MTDE");
    const chunk_slice_t *mtdo = find_chunk(chunks, n_chunks, "MTDO");
    if (mtkt && mtlu && mtde && mtdo && mtkt->payload_size >= 4U) {
        uint32_t n = rd_u32_le(buf + mtkt->payload_off);
        if (4ULL + (uint64_t)n * 12ULL > (uint64_t)mtkt->payload_size) {
            snprintf(rep->error, sizeof(rep->error), "MTKT entry count %" PRIu32 " overflows chunk", n);
            return 0;
        }
        uint32_t p = mtkt->payload_off + 4U;
        for (uint32_t i = 0; i < n; i++) {
            uint32_t olut = rd_u32_le(buf + p + 8U);
            p += 12U;
            if ((uint64_t)olut + 8ULL > (uint64_t)mtlu->payload_size) {
                snprintf(rep->error, sizeof(rep->error), "MTLU olut %" PRIu32 " out of bounds", olut);
                return 0;
            }
            uint32_t lpos = mtlu->payload_off + olut;
            uint32_t lk = rd_u32_le(buf + lpos);
            uint32_t ln = rd_u32_le(buf + lpos + 4U);
            uint32_t rstride = lk * 4U + 8U;
            if (lk > 64U || (uint64_t)olut + 8ULL + (uint64_t)ln * (uint64_t)rstride > (uint64_t)mtlu->payload_size) {
                snprintf(rep->error, sizeof(rep->error), "MTLU row table overflow at olut %" PRIu32, olut);
                return 0;
            }
            uint32_t rpos = lpos + 8U;
            for (uint32_t r = 0; r < ln; r++) {
                uint32_t odef = rd_u32_le(buf + rpos + lk * 4U);
                uint32_t odot = rd_u32_le(buf + rpos + lk * 4U + 4U);
                rpos += rstride;
                if (!check_def_dot_pair(buf, mtde, odef, mtdo, odot, pool, "MTDE/MTDO", &rep->checked_pool_refs, NULL, rep->error, sizeof(rep->error))) {
                    return 0;
                }
            }
        }
    }

    /* MTKL */
    const chunk_slice_t *mtkl = find_chunk(chunks, n_chunks, "MTKL");
    if (mtkl && mtkl->payload_size >= 4U) {
        uint32_t n = rd_u32_le(buf + mtkl->payload_off);
        if (4ULL + (uint64_t)n * 8ULL > (uint64_t)mtkl->payload_size) {
            snprintf(rep->error, sizeof(rep->error), "MTKL entry count %" PRIu32 " overflows chunk", n);
            return 0;
        }
        for (uint32_t i = 0; i < n; i++) {
            uint32_t poff = rd_u32_le(buf + mtkl->payload_off + 4U + i * 8U + 4U);
            if (!check_pool_blob(buf, pool, poff, "MTKL", &rep->checked_pool_refs, rep->error, sizeof(rep->error))) {
                return 0;
            }
        }
    }

    /* VCCD */
    const chunk_slice_t *vccd = find_chunk(chunks, n_chunks, "VCCD");
    if (vccd && vccd->payload_size >= 12U) {
        uint32_t end = vccd->payload_off + vccd->payload_size;
        uint32_t nsg = rd_u32_le(buf + vccd->payload_off + 8U);
        uint32_t sg_pos = vccd->payload_off + 12U;
        for (uint32_t s = 0; s < nsg && sg_pos + 24U <= end; s++) {
            uint32_t tbl_sz = rd_u32_le(buf + sg_pos + 4U);
            if (tbl_sz < 16U || (uint64_t)sg_pos + 8ULL + (uint64_t)tbl_sz > (uint64_t)end) {
                snprintf(rep->error, sizeof(rep->error), "VCCD sg table overflow at index %" PRIu32, s);
                return 0;
            }
            uint32_t sg_end = sg_pos + 8U + tbl_sz;
            uint32_t num_ct = rd_u32_le(buf + sg_pos + 20U);
            uint32_t ct_pos = sg_pos + 24U;
            for (uint32_t ct = 0; ct < num_ct && ct_pos + 16U <= sg_end; ct++) {
                uint32_t ctsz = rd_u32_le(buf + ct_pos);
                if (ctsz < 12U || (uint64_t)ct_pos + 4ULL + (uint64_t)ctsz > (uint64_t)sg_end) {
                    snprintf(rep->error, sizeof(rep->error), "VCCD ckvTable overflow at index %" PRIu32, ct);
                    return 0;
                }
                uint32_t ct_end = ct_pos + 4U + ctsz;
                uint32_t cal_data_sz = rd_u32_le(buf + ct_pos + 8U);
                uint32_t num_objs = rd_u32_le(buf + ct_pos + 12U);
                uint32_t obj_pos = ct_pos + 16U;
                uint64_t raw_objs_end = (uint64_t)ct_pos + 12ULL + (uint64_t)cal_data_sz;
                uint32_t objs_end = raw_objs_end < (uint64_t)ct_end ? (uint32_t)raw_objs_end : ct_end;
                for (uint32_t o = 0; o < num_objs && obj_pos + 12U <= objs_end; o++) {
                    uint32_t num_offs = rd_u32_le(buf + obj_pos + 8U);
                    if ((uint64_t)obj_pos + 12ULL + (uint64_t)num_offs * 4ULL > (uint64_t)objs_end) {
                        snprintf(rep->error, sizeof(rep->error), "VCCD calObj pool offset array overflow");
                        return 0;
                    }
                    for (uint32_t k = 0; k < num_offs; k++) {
                        uint32_t poff = rd_u32_le(buf + obj_pos + 12U + k * 4U);
                        if (!check_pool_blob(buf, pool, poff, "VCCD", &rep->checked_pool_refs, rep->error, sizeof(rep->error))) {
                            return 0;
                        }
                    }
                    obj_pos += 12U + num_offs * 4U;
                }
                ct_pos = ct_end;
            }
            sg_pos = sg_end;
        }
    }

    /* GALS */
    const chunk_slice_t *gals = find_chunk(chunks, n_chunks, "GALS");
    if (gals && gals->payload_size >= 4U) {
        uint32_t num_tables = rd_u32_le(buf + gals->payload_off);
        uint32_t pos = gals->payload_off + 4U;
        uint32_t end = gals->payload_off + gals->payload_size;
        for (uint32_t t = 0; t < num_tables; t++) {
            if ((uint64_t)pos + 8ULL > (uint64_t)end) {
                snprintf(rep->error, sizeof(rep->error), "Truncated GALS table %" PRIu32, t);
                return 0;
            }
            uint32_t nk = rd_u32_le(buf + pos);
            uint32_t ne = rd_u32_le(buf + pos + 4U);
            pos += 8U;
            uint64_t stride = (uint64_t)nk * 8ULL + 4ULL;
            if (nk > 64U || (uint64_t)pos + (uint64_t)ne * stride > (uint64_t)end) {
                snprintf(rep->error, sizeof(rep->error), "GALS entry overflow in table %" PRIu32, t);
                return 0;
            }
            for (uint32_t e = 0; e < ne; e++) {
                uint32_t poff = rd_u32_le(buf + pos + nk * 8U);
                pos += (uint32_t)stride;
                if (!check_pool_blob(buf, pool, poff, "GALS", &rep->checked_pool_refs, rep->error, sizeof(rep->error))) {
                    return 0;
                }
            }
        }
    }

    rep->structural_ok = 1;
    return 1;
}

static int verify_legacy_structure(const uint8_t *buf, uint32_t file_size, verify_report_t *rep) {
    rep->generation = "LEGACY_QCMSNDDB";
    if (file_size < 32U) {
        snprintf(rep->error, sizeof(rep->error), "QCMSNDDB file too small (%" PRIu32 " < 32)", file_size);
        return 0;
    }
    uint32_t dlen1 = rd_u32_le(buf + 24U);
    uint32_t dlen2 = rd_u32_le(buf + 28U);
    if (dlen1 != dlen2) {
        snprintf(
            rep->error,
            sizeof(rep->error),
            "QCMSNDDB preamble length mismatch (d1=%" PRIu32 ", d2=%" PRIu32 ", file=%" PRIu32 ")",
            dlen1,
            dlen2,
            file_size
        );
        return 0;
    }

    chunk_slice_t chunks[128];
    uint32_t n_chunks = 0;
    uint32_t off = 32U;
    while (off + 12U <= file_size) {
        int all_zero = 1;
        for (int i = 0; i < 8; i++) {
            if (buf[off + (uint32_t)i] != 0U) all_zero = 0;
        }
        if (all_zero) break;
        if (n_chunks >= 128U) {
            snprintf(rep->error, sizeof(rep->error), "Too many QCMSNDDB chunks (>128)");
            return 0;
        }
        for (int i = 0; i < 8; i++) {
            uint8_t c = buf[off + (uint32_t)i];
            if (c < 32U || c > 126U) {
                snprintf(rep->error, sizeof(rep->error), "Non-ASCII QCMSNDDB chunk tag at 0x%" PRIx32, off);
                return 0;
            }
            chunks[n_chunks].tag[i] = (char)c;
        }
        chunks[n_chunks].tag[8] = '\0';
        uint32_t csz = rd_u32_le(buf + off + 8U);
        if ((uint64_t)off + 12ULL + (uint64_t)csz > (uint64_t)file_size) {
            snprintf(rep->error, sizeof(rep->error), "Legacy chunk '%s' overflows file (size=%" PRIu32 ")", chunks[n_chunks].tag, csz);
            return 0;
        }
        chunks[n_chunks].header_off = off;
        chunks[n_chunks].payload_off = off + 12U;
        chunks[n_chunks].payload_size = csz;
        n_chunks++;
        off += 12U + csz;
    }
    int trailing_zeros_ok = 1;
    for (uint32_t z = off; z < file_size; z++) {
        if (buf[z] != 0U) {
            trailing_zeros_ok = 0;
            break;
        }
    }
    uint64_t effective_end = trailing_zeros_ok ? (uint64_t)off : (uint64_t)file_size;
    if ((uint64_t)dlen1 + 32ULL != (uint64_t)file_size &&
        (uint64_t)dlen1 + 24ULL != (uint64_t)file_size &&
        (uint64_t)dlen1 + 32ULL != effective_end &&
        (uint64_t)dlen1 + 24ULL != effective_end) {
        snprintf(
            rep->error,
            sizeof(rep->error),
            "QCMSNDDB preamble length mismatch (d1=%" PRIu32 ", end=%" PRIu64 ", file=%" PRIu32 ")",
            dlen1,
            effective_end,
            file_size
        );
        return 0;
    }
    rep->chunk_count = n_chunks;

    const chunk_slice_t *data_pool = find_chunk(chunks, n_chunks, "DATAPOOL");
    if (!data_pool) {
        snprintf(rep->error, sizeof(rep->error), "Missing required QCMSNDDB DATAPOOL chunk");
        return 0;
    }

    static const struct {
        const char *lut;
        const char *cdft;
        const char *cdot;
        uint32_t def_entry_bytes;
    } kTables[] = {
        /* QCMSNDDB v1 (8-byte CDFT: MID + PID) */
        { "ACGILUT0", "ACGICDFT", "ACGICDOT", 8U },
        { "ACGDLUT0", "ACGDCDFT", "ACGDCDOT", 8U },
        { "AVOLLUT0", "AVOLCDFT", "AVOLCDOT", 8U },
        { "AFECLUT0", "AFECCDFT", "AFECCDOT", 8U },
        { "AFE LUT0", "AFE CDFT", "AFE CDOT", 8U },
        { "ASTMLUT0", "ASTMCDFT", "ASTMCDOT", 8U },
        { "VST2LUT0", "VST2CDFT", "VST2CDOT", 8U },
        /* QCMSNDDB v2 IID (12-byte CDFT: MID + IID + PID) */
        { "AGIILUT0", "AGIICDFT", "AGIICDOT", 12U },
        { "AVIILUT0", "AVIICDFT", "AVIICDOT", 12U },
        { "AFEILUT0", "AFEICDFT", "AFEICDOT", 12U },
        { "ASTILUT0", "ASTICDFT", "ASTICDOT", 12U },
        { "VS2ILUT0", "VS2ICDFT", "VS2ICDOT", 12U },
    };

    for (size_t t = 0; t < sizeof(kTables) / sizeof(kTables[0]); t++) {
        const chunk_slice_t *lut = find_chunk(chunks, n_chunks, kTables[t].lut);
        const chunk_slice_t *cdft = find_chunk(chunks, n_chunks, kTables[t].cdft);
        const chunk_slice_t *cdot = find_chunk(chunks, n_chunks, kTables[t].cdot);
        if (!lut || !cdft || !cdot || lut->payload_size <= 4U) continue;
        uint32_t entries = rd_u32_le(buf + lut->payload_off);
        if (entries == 0U) continue;
        uint32_t rem = lut->payload_size - 4U;
        if (rem % entries != 0U) {
            snprintf(rep->error, sizeof(rep->error), "Malformed %s stride (size=%" PRIu32 ", entries=%" PRIu32 ")", kTables[t].lut, lut->payload_size, entries);
            return 0;
        }
        uint32_t stride = rem / entries;
        if (stride < 12U || (stride % 4U) != 0U) continue;
        uint32_t rpos = lut->payload_off + 4U;
        for (uint32_t r = 0; r < entries; r++) {
            uint32_t cdft_off = rd_u32_le(buf + rpos + stride - 8U);
            uint32_t cdot_off = rd_u32_le(buf + rpos + stride - 4U);
            rpos += stride;
            if (!check_def_dot_pair_ex(buf, cdft, cdft_off, kTables[t].def_entry_bytes, cdot, cdot_off, data_pool, kTables[t].cdot, &rep->checked_pool_refs, NULL, rep->error, sizeof(rep->error))) {
                return 0;
            }
            rep->graph_count++;
        }
    }

    rep->structural_ok = 1;
    return 1;
}

static int prepare_acdb_init_path(const char *orig_path, char *out_path, size_t out_cap, int *out_is_temp) {
    *out_is_temp = 0;
    size_t len = strlen(orig_path);
    int has_ext = (len >= 5U && strcmp(orig_path + len - 5U, ".acdb") == 0);
    if (has_ext && len < 250U && orig_path[0] == '/') {
        snprintf(out_path, out_cap, "%s", orig_path);
        return 1;
    }

    const char *tmp_dir = "/data/local/tmp";
    if (!dir_exists(tmp_dir) || access(tmp_dir, W_OK) != 0) {
        tmp_dir = getenv("TMPDIR");
        if (!tmp_dir || !dir_exists(tmp_dir)) tmp_dir = "/dev/tmp";
    }
    snprintf(out_path, out_cap, "%s/.nls_acdb_verify_%d.acdb", tmp_dir, (int)getpid());
    unlink(out_path);

    char real_buf[4096];
    const char *link_target = realpath(orig_path, real_buf) ? real_buf : orig_path;
    if (symlink(link_target, out_path) == 0) {
        *out_is_temp = 1;
        return 1;
    }

    /* Fallback: copy file when symlink across filesystems/SELinux is denied */
    int in_fd = open(orig_path, O_RDONLY);
    if (in_fd < 0) return 0;
    int out_fd = open(out_path, O_WRONLY | O_CREAT | O_TRUNC, 0600);
    if (out_fd < 0) {
        close(in_fd);
        return 0;
    }
    uint8_t cbuf[32768];
    ssize_t n;
    int copy_ok = 1;
    while ((n = read(in_fd, cbuf, sizeof(cbuf))) > 0) {
        ssize_t w = 0;
        while (w < n) {
            ssize_t nw = write(out_fd, cbuf + w, (size_t)(n - w));
            if (nw <= 0) {
                copy_ok = 0;
                break;
            }
            w += nw;
        }
        if (!copy_ok) break;
    }
    if (n < 0) copy_ok = 0;
    close(in_fd);
    close(out_fd);
    if (!copy_ok) {
        unlink(out_path);
        return 0;
    }
    *out_is_temp = 1;
    return 1;
}

static int run_vendor_libar_acdb_verification(
    const char *acdb_file_path,
    const char *lib_path,
    int require_vendor,
    const sample_gkv_t *gkvs,
    uint32_t gkv_count,
    sample_cal_probe_t *cal_probes,
    uint32_t cal_probe_count,
    verify_report_t *rep
) {
    dlerror();
    void *handle = dlopen(lib_path, RTLD_NOW | RTLD_LOCAL);
    if (!handle) {
        const char *dl_err = dlerror();
        snprintf(rep->vendor_load_note, sizeof(rep->vendor_load_note), "dlopen(%s) unavailable: %s", lib_path, dl_err ? dl_err : "unknown");
        if (require_vendor) {
            snprintf(rep->error, sizeof(rep->error), "%s", rep->vendor_load_note);
            return 0;
        }
        return 1; /* Structural verification stands when non-root namespace blocks vendor dlopen */
    }

    fn_acdb_init_t fn_init = (fn_acdb_init_t)dlsym(handle, "acdb_init");
    fn_acdb_deinit_t fn_deinit = (fn_acdb_deinit_t)dlsym(handle, "acdb_deinit");
    fn_acdb_ioctl_t fn_ioctl = (fn_acdb_ioctl_t)dlsym(handle, "acdb_ioctl");
    if (!fn_init || !fn_deinit || !fn_ioctl) {
        snprintf(rep->vendor_load_note, sizeof(rep->vendor_load_note), "Missing acdb_init/acdb_ioctl/acdb_deinit in %s", lib_path);
        dlclose(handle);
        if (require_vendor) {
            snprintf(rep->error, sizeof(rep->error), "%s", rep->vendor_load_note);
            return 0;
        }
        return 1;
    }

    rep->vendor_lib_available = 1;
    snprintf(rep->engine, sizeof(rep->engine), "%s", lib_path);

    char staged_path[256];
    int is_temp = 0;
    if (!prepare_acdb_init_path(acdb_file_path, staged_path, sizeof(staged_path), &is_temp)) {
        snprintf(rep->error, sizeof(rep->error), "Failed to stage .acdb path (<256 chars) for acdb_init");
        dlclose(handle);
        return 0;
    }
    if (is_temp) {
        snprintf(g_temp_staged_path, sizeof(g_temp_staged_path), "%s", staged_path);
    }
    g_vendor_in_progress = 1;
    install_vendor_crash_handlers();

    acdb_init_files_t init_files;
    memset(&init_files, 0, sizeof(init_files));
    init_files.num_files = 1U;
    init_files.files[0].file_name_len = (uint32_t)strlen(staged_path);
    snprintf(init_files.files[0].file_name, sizeof(init_files.files[0].file_name), "%s", staged_path);

    int32_t rc = fn_init(&init_files, NULL);
    rep->acdb_init_rc = rc;
    if (rc != AR_EOK) {
        snprintf(rep->error, sizeof(rep->error), "libar-acdb acdb_init rejected file (rc=%" PRId32 " / 0x%" PRIx32 ")", rc, (uint32_t)rc);
        if (is_temp) {
            unlink(staged_path);
            g_temp_staged_path[0] = '\0';
        }
        g_vendor_in_progress = 0;
        dlclose(handle);
        return 0;
    }

    int ioctl_failed = 0;

    /* 1. Verify ACDB_CMD_GET_GRAPH across sample GKVs */
    for (uint32_t i = 0; i < gkv_count; i++) {
        acdb_kv_pair_t local_kvs[MAX_KV_PAIRS];
        memcpy(local_kvs, gkvs[i].kvs, gkvs[i].num_keys * sizeof(acdb_kv_pair_t));

        acdb_key_vector_t req;
        req.num_keys = gkvs[i].num_keys;
        req.kvs = local_kvs;

        acdb_get_graph_rsp_t sz_rsp;
        memset(&sz_rsp, 0, sizeof(sz_rsp));

        rep->ioctl_graphs_queried++;
        int32_t grc = fn_ioctl(
            ACDB_CMD_GET_GRAPH,
            &req,
            (uint32_t)sizeof(req),
            &sz_rsp,
            (uint32_t)sizeof(sz_rsp)
        );
        if (grc != AR_EOK) {
            snprintf(rep->error, sizeof(rep->error), "ACDB_CMD_GET_GRAPH size query failed on sample %" PRIu32 " (rc=%" PRId32 ")", i, grc);
            ioctl_failed = 1;
            break;
        }
        if (sz_rsp.size > 0U && sz_rsp.size <= (1024U * 1024U)) {
            void *gbuf = calloc(1U, sz_rsp.size);
            if (gbuf) {
                acdb_get_graph_rsp_t data_rsp;
                memset(&data_rsp, 0, sizeof(data_rsp));
                data_rsp.size = sz_rsp.size;
                data_rsp.sg_conn_list = gbuf;
                grc = fn_ioctl(
                    ACDB_CMD_GET_GRAPH,
                    &req,
                    (uint32_t)sizeof(req),
                    &data_rsp,
                    (uint32_t)sizeof(data_rsp)
                );
                free(gbuf);
                if (grc != AR_EOK) {
                    snprintf(rep->error, sizeof(rep->error), "ACDB_CMD_GET_GRAPH payload fetch failed on sample %" PRIu32 " (rc=%" PRId32 ")", i, grc);
                    ioctl_failed = 1;
                    break;
                }
            }
        }
        rep->ioctl_graphs_succeeded++;
    }

    /* 2. Verify ACDB_CMD_GET_SUBGRAPH_CAL_DATA_NONPERSIST (including highest-poolOff CoW blobs) */
    if (!ioctl_failed) {
        for (uint32_t i = 0; i < cal_probe_count; i++) {
            uint32_t sg_id = cal_probes[i].subgraph_id;
            acdb_kv_pair_t local_ckv[MAX_KV_PAIRS];
            if (cal_probes[i].num_keys > 0U) {
                memcpy(local_ckv, cal_probes[i].ckv, cal_probes[i].num_keys * sizeof(acdb_kv_pair_t));
            }

            acdb_sg_cal_req_t cal_req;
            memset(&cal_req, 0, sizeof(cal_req));
            cal_req.num_subgraphs = 1U;
            cal_req.subgraph_ids = &sg_id;
            cal_req.ckv_prior.num_keys = 0U;
            cal_req.ckv_prior.kvs = NULL;
            cal_req.ckv_new.num_keys = cal_probes[i].num_keys;
            cal_req.ckv_new.kvs = cal_probes[i].num_keys > 0U ? local_ckv : NULL;

            acdb_blob_rsp_t sz_rsp;
            memset(&sz_rsp, 0, sizeof(sz_rsp));

            rep->ioctl_cal_queried++;
            int32_t crc = fn_ioctl(
                ACDB_CMD_GET_SUBGRAPH_CAL_DATA_NONPERSIST,
                &cal_req,
                (uint32_t)sizeof(cal_req),
                &sz_rsp,
                (uint32_t)sizeof(sz_rsp)
            );
            if (crc == AR_ENOTEXIST) {
                /* Subgraph row contains only HW-offloaded or empty non-persist params */
                continue;
            }
            if (crc != AR_EOK) {
                snprintf(
                    rep->error,
                    sizeof(rep->error),
                    "ACDB_CMD_GET_SUBGRAPH_CAL_DATA_NONPERSIST size query failed for sg 0x%" PRIx32 " (rc=%" PRId32 ")",
                    sg_id,
                    crc
                );
                ioctl_failed = 1;
                break;
            }
            if (sz_rsp.size > 0U && sz_rsp.size <= (16U * 1024U * 1024U)) {
                void *cbuf = calloc(1U, sz_rsp.size);
                if (cbuf) {
                    acdb_blob_rsp_t data_rsp;
                    data_rsp.size = sz_rsp.size;
                    data_rsp.buf = cbuf;
                    crc = fn_ioctl(
                        ACDB_CMD_GET_SUBGRAPH_CAL_DATA_NONPERSIST,
                        &cal_req,
                        (uint32_t)sizeof(cal_req),
                        &data_rsp,
                        (uint32_t)sizeof(data_rsp)
                    );
                    free(cbuf);
                    if (crc != AR_EOK) {
                        snprintf(
                            rep->error,
                            sizeof(rep->error),
                            "ACDB_CMD_GET_SUBGRAPH_CAL_DATA_NONPERSIST payload read failed for sg 0x%" PRIx32 " (rc=%" PRId32 ")",
                            sg_id,
                            crc
                        );
                        ioctl_failed = 1;
                        break;
                    }
                }
            }
            rep->ioctl_cal_succeeded++;
        }
    }

    /* 3. Verify ACDB_CMD_GET_SUBGRAPH_CAL_DATA_PERSIST across sample probes */
    if (!ioctl_failed) {
        for (uint32_t i = 0; i < cal_probe_count; i++) {
            uint32_t sg_id = cal_probes[i].subgraph_id;
            acdb_kv_pair_t local_ckv[MAX_KV_PAIRS];
            if (cal_probes[i].num_keys > 0U) {
                memcpy(local_ckv, cal_probes[i].ckv, cal_probes[i].num_keys * sizeof(acdb_kv_pair_t));
            }

            acdb_sg_cal_req_t cal_req;
            memset(&cal_req, 0, sizeof(cal_req));
            cal_req.num_subgraphs = 1U;
            cal_req.subgraph_ids = &sg_id;
            cal_req.ckv_prior.num_keys = 0U;
            cal_req.ckv_prior.kvs = NULL;
            cal_req.ckv_new.num_keys = cal_probes[i].num_keys;
            cal_req.ckv_new.kvs = cal_probes[i].num_keys > 0U ? local_ckv : NULL;

            acdb_sg_persist_cal_rsp_t sz_rsp;
            memset(&sz_rsp, 0, sizeof(sz_rsp));

            int32_t prc = fn_ioctl(
                ACDB_CMD_GET_SUBGRAPH_CAL_DATA_PERSIST,
                &cal_req,
                (uint32_t)sizeof(cal_req),
                &sz_rsp,
                (uint32_t)sizeof(sz_rsp)
            );
            if (prc == AR_ENOTEXIST) {
                continue;
            }
            if (prc != AR_EOK) {
                snprintf(
                    rep->error,
                    sizeof(rep->error),
                    "ACDB_CMD_GET_SUBGRAPH_CAL_DATA_PERSIST size query failed for sg 0x%" PRIx32 " (rc=%" PRId32 ")",
                    sg_id,
                    prc
                );
                ioctl_failed = 1;
                break;
            }
            if (sz_rsp.cal_data_size > 0U && sz_rsp.cal_data_size <= (16U * 1024U * 1024U)) {
                void *pbuf = calloc(1U, sz_rsp.cal_data_size);
                if (pbuf) {
                    acdb_sg_persist_cal_rsp_t data_rsp;
                    memset(&data_rsp, 0, sizeof(data_rsp));
                    data_rsp.num_sg_ids = sz_rsp.num_sg_ids;
                    data_rsp.cal_data_size = sz_rsp.cal_data_size;
                    data_rsp.cal_data = pbuf;
                    prc = fn_ioctl(
                        ACDB_CMD_GET_SUBGRAPH_CAL_DATA_PERSIST,
                        &cal_req,
                        (uint32_t)sizeof(cal_req),
                        &data_rsp,
                        (uint32_t)sizeof(data_rsp)
                    );
                    free(pbuf);
                    if (prc != AR_EOK) {
                        snprintf(
                            rep->error,
                            sizeof(rep->error),
                            "ACDB_CMD_GET_SUBGRAPH_CAL_DATA_PERSIST payload read failed for sg 0x%" PRIx32 " (rc=%" PRId32 ")",
                            sg_id,
                            prc
                        );
                        ioctl_failed = 1;
                        break;
                    }
                }
            }
        }
    }

    fn_deinit();
    g_vendor_in_progress = 0;
    if (is_temp) {
        unlink(staged_path);
        g_temp_staged_path[0] = '\0';
    }
    /* Intentionally skip dlclose(handle) if vendor atexit/__on_dlclose hooks exist?
     * Note: libar-acdb.so exports clean __on_dlclose, and our process exits immediately right after printing JSON. */

    if (ioctl_failed) return 0;
    if (gkv_count > 0U && rep->ioctl_graphs_succeeded == 0U) {
        snprintf(rep->error, sizeof(rep->error), "libar-acdb resolved 0 sample graphs");
        return 0;
    }
    rep->vendor_lib_verified = 1;
    return 1;
}

static void print_usage(const char *prog) {
    fprintf(
        stderr,
        "Usage: %s --verify <path_to_acdb> [--lib <libar-acdb.so>] [--structural-only] [--require-vendor]\n",
        prog
    );
}

int main(int argc, char **argv) {
    const char *verify_path = NULL;
    const char *explicit_lib = NULL;
    int structural_only = 0;
    int require_vendor = 0;

    for (int i = 1; i < argc; i++) {
        if (strcmp(argv[i], "--verify") == 0 && i + 1 < argc) {
            verify_path = argv[++i];
        } else if (strcmp(argv[i], "--lib") == 0 && i + 1 < argc) {
            explicit_lib = argv[++i];
        } else if (strcmp(argv[i], "--structural-only") == 0) {
            structural_only = 1;
        } else if (strcmp(argv[i], "--require-vendor") == 0) {
            require_vendor = 1;
        } else if (strcmp(argv[i], "--help") == 0 || strcmp(argv[i], "-h") == 0) {
            print_usage(argv[0]);
            return 0;
        }
    }

    if (!verify_path) {
        print_usage(argv[0]);
        return 2;
    }

    const char *vendor_lib = structural_only ? NULL : discover_vendor_acdb_lib(explicit_lib);
    if (!structural_only && vendor_lib) {
        maybe_reexec_with_vendor_ld_path(argc, argv, vendor_lib);
    }

    verify_report_t rep;
    memset(&rep, 0, sizeof(rep));
    rep.generation = "UNKNOWN";
    rep.acdb_init_rc = -1;
    snprintf(rep.engine, sizeof(rep.engine), "acdb_probe-structural");

    mapped_file_t mf;
    if (!map_entire_file(verify_path, &mf, rep.error, sizeof(rep.error))) {
        print_report_json(&rep);
        return 1;
    }
    uint8_t *buf = mf.data;
    uint32_t file_size = mf.size;
    rep.file_size = file_size;

    int all_zero = 1;
    for (uint32_t i = 0; i < file_size; i++) {
        if (buf[i] != 0U) {
            all_zero = 0;
            break;
        }
    }
    if (all_zero) {
        rep.generation = "ZEROED_EMPTY";
        snprintf(rep.error, sizeof(rep.error), "Zeroed ACDB placeholder file");
        release_mapped_file(&mf);
        print_report_json(&rep);
        return 1;
    }

    sample_gkv_t sample_gkvs[MAX_SAMPLE_GKVS];
    uint32_t sample_gkv_count = 0;
    sample_cal_probe_t sample_cals[MAX_SAMPLE_CAL_PROBES];
    uint32_t sample_cal_count = 0;

    if (file_size >= 12U && memcmp(buf, "ACDB", 4) == 0) {
        if (!verify_audioreach_structure(
                buf,
                file_size,
                &rep,
                sample_gkvs,
                &sample_gkv_count,
                sample_cals,
                &sample_cal_count)) {
            release_mapped_file(&mf);
            print_report_json(&rep);
            return 1;
        }
        release_mapped_file(&mf);
        buf = NULL;

        if (!structural_only) {
            if (vendor_lib) {
                if (!run_vendor_libar_acdb_verification(
                        verify_path,
                        vendor_lib,
                        require_vendor,
                        sample_gkvs,
                        sample_gkv_count,
                        sample_cals,
                        sample_cal_count,
                        &rep)) {
                    print_report_json(&rep);
                    return 1;
                }
            } else if (require_vendor) {
                snprintf(rep.error, sizeof(rep.error), "Required vendor libar-acdb.so not found on device");
                print_report_json(&rep);
                return 1;
            }
        }
        rep.ok = 1;
        print_report_json(&rep);
        return 0;
    }

    if (file_size >= 32U && memcmp(buf, "QCMSNDDB", 8) == 0) {
        int ok = verify_legacy_structure(buf, file_size, &rep);
        release_mapped_file(&mf);
        if (!ok) {
            print_report_json(&rep);
            return 1;
        }
        rep.ok = 1;
        print_report_json(&rep);
        return 0;
    }

    snprintf(rep.error, sizeof(rep.error), "Unrecognized ACDB magic header");
    release_mapped_file(&mf);
    print_report_json(&rep);
    return 1;
}
