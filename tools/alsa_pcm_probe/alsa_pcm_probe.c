#include <errno.h>
#include <fcntl.h>
#include <stdint.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <strings.h>
#include <sys/ioctl.h>
#include <unistd.h>
#include <sound/asound.h>

static const unsigned int kCandidateRates[] = {
    44100, 48000, 88200, 96000, 176400, 192000, 352800, 384000
};

struct fmt_name {
    int bit;
    const char *name;
};

static const struct fmt_name kFormatNames[] = {
    { SNDRV_PCM_FORMAT_S8, "S8" },
    { SNDRV_PCM_FORMAT_U8, "U8" },
    { SNDRV_PCM_FORMAT_S16_LE, "S16_LE" },
    { SNDRV_PCM_FORMAT_S24_LE, "S24_LE" },
    { SNDRV_PCM_FORMAT_S24_3LE, "S24_3LE" },
    { SNDRV_PCM_FORMAT_S32_LE, "S32_LE" },
    { SNDRV_PCM_FORMAT_FLOAT_LE, "FLOAT_LE" },
    { SNDRV_PCM_FORMAT_FLOAT64_LE, "FLOAT64_LE" },
    { SNDRV_PCM_FORMAT_IEC958_SUBFRAME_LE, "IEC958_SUBFRAME_LE" },
};

static void init_open_hw_params(struct snd_pcm_hw_params *params) {
    memset(params, 0, sizeof(*params));
    for (int i = SNDRV_PCM_HW_PARAM_FIRST_MASK; i <= SNDRV_PCM_HW_PARAM_LAST_MASK; i++) {
        struct snd_mask *m = &params->masks[i - SNDRV_PCM_HW_PARAM_FIRST_MASK];
        memset(m->bits, 0xff, sizeof(m->bits));
    }
    for (int i = SNDRV_PCM_HW_PARAM_FIRST_INTERVAL; i <= SNDRV_PCM_HW_PARAM_LAST_INTERVAL; i++) {
        struct snd_interval *iv = &params->intervals[i - SNDRV_PCM_HW_PARAM_FIRST_INTERVAL];
        iv->min = 0;
        iv->max = ~0U;
        iv->openmin = 0;
        iv->openmax = 0;
        iv->integer = 0;
        iv->empty = 0;
    }
    params->rmask = ~0U;
    params->cmask = 0;
    params->info = ~0U;
}

static int mask_test(const struct snd_mask *m, int bit) {
    if (bit < 0) return 0;
    unsigned int idx = (unsigned int)bit / 32U;
    unsigned int off = (unsigned int)bit % 32U;
    if (idx >= SNDRV_MASK_MAX) return 0;
    return (m->bits[idx] & (1U << off)) != 0U;
}

static void trim_trailing_ws(char *s) {
    size_t len = strlen(s);
    while (len > 0 && (s[len - 1] == ' ' || s[len - 1] == '\t' || s[len - 1] == '\r' || s[len - 1] == '\n')) {
        s[--len] = '\0';
    }
}

static void sanitize_tsv_field(char *s) {
    for (char *p = s; *p != '\0'; p++) {
        if (*p == '\t' || *p == '\r' || *p == '\n') *p = ' ';
    }
}

static void probe_pcm(int card, int device, const char *pcm_name) {
    char dev_path[64];
    snprintf(dev_path, sizeof(dev_path), "/dev/snd/pcmC%dD%dp", card, device);

    int fd = open(dev_path, O_RDWR | O_NONBLOCK);
    if (fd < 0 && (errno == EACCES || errno == EROFS)) {
        fd = open(dev_path, O_RDONLY | O_NONBLOCK);
    }
    if (fd < 0) {
        if (errno == EBUSY) {
            printf("%d\t%d\t%s\tBUSY\t0\t0\t0\t0\t0\t\t\n", card, device, pcm_name);
        } else {
            printf("%d\t%d\t%s\tERR:%d\t0\t0\t0\t0\t0\t\t\n", card, device, pcm_name, errno);
        }
        return;
    }

    struct snd_pcm_hw_params base;
    init_open_hw_params(&base);
    if (ioctl(fd, SNDRV_PCM_IOCTL_HW_REFINE, &base) < 0) {
        int e = errno;
        close(fd);
        if (e == EBUSY) {
            printf("%d\t%d\t%s\tBUSY\t0\t0\t0\t0\t0\t\t\n", card, device, pcm_name);
        } else {
            printf("%d\t%d\t%s\tERR:%d\t0\t0\t0\t0\t0\t\t\n", card, device, pcm_name, e);
        }
        return;
    }

    const struct snd_mask *fmt_mask = &base.masks[SNDRV_PCM_HW_PARAM_FORMAT - SNDRV_PCM_HW_PARAM_FIRST_MASK];
    const struct snd_interval *rate_iv = &base.intervals[SNDRV_PCM_HW_PARAM_RATE - SNDRV_PCM_HW_PARAM_FIRST_INTERVAL];
    const struct snd_interval *bits_iv = &base.intervals[SNDRV_PCM_HW_PARAM_SAMPLE_BITS - SNDRV_PCM_HW_PARAM_FIRST_INTERVAL];
    const struct snd_interval *ch_iv = &base.intervals[SNDRV_PCM_HW_PARAM_CHANNELS - SNDRV_PCM_HW_PARAM_FIRST_INTERVAL];

    char formats_buf[256] = {0};
    size_t fmt_pos = 0;
    for (size_t i = 0; i < sizeof(kFormatNames) / sizeof(kFormatNames[0]); i++) {
        if (mask_test(fmt_mask, kFormatNames[i].bit)) {
            int n = snprintf(
                formats_buf + fmt_pos,
                sizeof(formats_buf) - fmt_pos,
                "%s%s",
                fmt_pos > 0 ? "," : "",
                kFormatNames[i].name
            );
            if (n > 0 && (size_t)n < sizeof(formats_buf) - fmt_pos) {
                fmt_pos += (size_t)n;
            }
        }
    }

    char rates_buf[256] = {0};
    size_t rate_pos = 0;
    for (size_t i = 0; i < sizeof(kCandidateRates) / sizeof(kCandidateRates[0]); i++) {
        unsigned int r = kCandidateRates[i];
        struct snd_pcm_hw_params probe;
        init_open_hw_params(&probe);
        struct snd_interval *riv = &probe.intervals[SNDRV_PCM_HW_PARAM_RATE - SNDRV_PCM_HW_PARAM_FIRST_INTERVAL];
        riv->min = r;
        riv->max = r;
        riv->openmin = 0;
        riv->openmax = 0;
        riv->integer = 1;
        riv->empty = 0;

        if (ioctl(fd, SNDRV_PCM_IOCTL_HW_REFINE, &probe) == 0) {
            const struct snd_interval *out_r = &probe.intervals[SNDRV_PCM_HW_PARAM_RATE - SNDRV_PCM_HW_PARAM_FIRST_INTERVAL];
            if (out_r->min == r && out_r->max == r) {
                int n = snprintf(
                    rates_buf + rate_pos,
                    sizeof(rates_buf) - rate_pos,
                    "%s%u",
                    rate_pos > 0 ? "," : "",
                    r
                );
                if (n > 0 && (size_t)n < sizeof(rates_buf) - rate_pos) {
                    rate_pos += (size_t)n;
                }
            }
        }
    }

    close(fd);
    printf(
        "%d\t%d\t%s\tOK\t%u\t%u\t%u\t%u\t%u\t%s\t%s\n",
        card,
        device,
        pcm_name,
        rate_iv->min,
        rate_iv->max,
        bits_iv->min,
        bits_iv->max,
        ch_iv->max,
        formats_buf,
        rates_buf
    );
}

static void sanitize_enum_field(char *s) {
    for (char *p = s; *p != '\0'; p++) {
        if (*p == '\t' || *p == '\r' || *p == '\n' || *p == '|') *p = ' ';
    }
}

#ifndef SNDRV_CTL_TLVT_DB_SCALE
#define SNDRV_CTL_TLVT_DB_SCALE 1
#endif
#ifndef SNDRV_CTL_TLVT_DB_MINMAX
#define SNDRV_CTL_TLVT_DB_MINMAX 4
#endif
#ifndef SNDRV_CTL_TLVT_DB_MINMAX_MUTE
#define SNDRV_CTL_TLVT_DB_MINMAX_MUTE 5
#endif
#ifndef SNDRV_CTL_TLVD_DB_SCALE_MUTE
#define SNDRV_CTL_TLVD_DB_SCALE_MUTE 0x10000
#endif
#ifndef SNDRV_CTL_TLVD_DB_SCALE_MASK
#define SNDRV_CTL_TLVD_DB_SCALE_MASK 0xffff
#endif

static const char *ctl_type_name(snd_ctl_elem_type_t type) {
    switch (type) {
        case SNDRV_CTL_ELEM_TYPE_BOOLEAN: return "BOOL";
        case SNDRV_CTL_ELEM_TYPE_INTEGER: return "INT";
        case SNDRV_CTL_ELEM_TYPE_INTEGER64: return "INT64";
        case SNDRV_CTL_ELEM_TYPE_ENUMERATED: return "ENUM";
        case SNDRV_CTL_ELEM_TYPE_BYTES: return "BYTE";
        case SNDRV_CTL_ELEM_TYPE_IEC958: return "IEC958";
        default: return "UNKNOWN";
    }
}

static int probe_controls(int card) {
    char dev_path[64];
    snprintf(dev_path, sizeof(dev_path), "/dev/snd/controlC%d", card);

    int fd = open(dev_path, O_RDWR | O_NONBLOCK);
    if (fd < 0 && (errno == EACCES || errno == EROFS)) {
        fd = open(dev_path, O_RDONLY | O_NONBLOCK);
    }
    if (fd < 0) {
        fprintf(stderr, "open %s failed: %d\n", dev_path, errno);
        return 1;
    }

    struct snd_ctl_elem_list list;
    memset(&list, 0, sizeof(list));
    if (ioctl(fd, SNDRV_CTL_IOCTL_ELEM_LIST, &list) < 0) {
        fprintf(stderr, "SNDRV_CTL_IOCTL_ELEM_LIST count failed: %d\n", errno);
        close(fd);
        return 1;
    }

    unsigned int count = list.count;
    if (count == 0) {
        close(fd);
        return 0;
    }

    struct snd_ctl_elem_id *pids = calloc(count, sizeof(struct snd_ctl_elem_id));
    if (!pids) {
        fprintf(stderr, "calloc elem_id[%u] failed\n", count);
        close(fd);
        return 1;
    }

    list.offset = 0;
    list.space = count;
    list.pids = pids;
    if (ioctl(fd, SNDRV_CTL_IOCTL_ELEM_LIST, &list) < 0) {
        fprintf(stderr, "SNDRV_CTL_IOCTL_ELEM_LIST fetch failed: %d\n", errno);
        free(pids);
        close(fd);
        return 1;
    }

    unsigned int used = list.used;
    for (unsigned int i = 0; i < used; i++) {
        struct snd_ctl_elem_info info;
        memset(&info, 0, sizeof(info));
        info.id = pids[i];
        if (ioctl(fd, SNDRV_CTL_IOCTL_ELEM_INFO, &info) < 0) {
            continue;
        }

        char name[128];
        memcpy(name, info.id.name, sizeof(info.id.name));
        name[sizeof(info.id.name)] = '\0';
        sanitize_tsv_field(name);
        trim_trailing_ws(name);

        const char *type_str = ctl_type_name(info.type);
        long long min_val = 0;
        long long max_val = 0;
        int has_bounds = 0;
        char enum_buf[2048];
        enum_buf[0] = '\0';
        char enum_names[128][65];
        unsigned int enum_count = 0;

        if (info.type == SNDRV_CTL_ELEM_TYPE_INTEGER) {
            min_val = info.value.integer.min;
            max_val = info.value.integer.max;
            has_bounds = 1;
        } else if (info.type == SNDRV_CTL_ELEM_TYPE_INTEGER64) {
            min_val = info.value.integer64.min;
            max_val = info.value.integer64.max;
            has_bounds = 1;
        } else if (info.type == SNDRV_CTL_ELEM_TYPE_ENUMERATED) {
            unsigned int items = info.value.enumerated.items;
            if (items > 128) items = 128;
            size_t epos = 0;
            for (unsigned int item = 0; item < items; item++) {
                struct snd_ctl_elem_info einfo;
                memset(&einfo, 0, sizeof(einfo));
                einfo.id = pids[i];
                einfo.value.enumerated.item = item;
                if (ioctl(fd, SNDRV_CTL_IOCTL_ELEM_INFO, &einfo) < 0) {
                    break;
                }
                char ename[65];
                memcpy(ename, einfo.value.enumerated.name, 64);
                ename[64] = '\0';
                sanitize_enum_field(ename);
                trim_trailing_ws(ename);
                memcpy(enum_names[enum_count], ename, sizeof(ename));
                enum_count++;
                int n = snprintf(
                    enum_buf + epos,
                    sizeof(enum_buf) - epos,
                    "%s%s",
                    epos > 0 ? "|" : "",
                    ename
                );
                if (n > 0 && (size_t)n < sizeof(enum_buf) - epos) {
                    epos += (size_t)n;
                }
            }
        }

        char val_buf[1600];
        val_buf[0] = '\0';
        int can_read = (info.access & SNDRV_CTL_ELEM_ACCESS_READ) != 0;
        if (can_read &&
            (info.type == SNDRV_CTL_ELEM_TYPE_BOOLEAN ||
             info.type == SNDRV_CTL_ELEM_TYPE_INTEGER ||
             info.type == SNDRV_CTL_ELEM_TYPE_INTEGER64 ||
             info.type == SNDRV_CTL_ELEM_TYPE_ENUMERATED ||
             info.type == SNDRV_CTL_ELEM_TYPE_BYTES)) {
            struct snd_ctl_elem_value val;
            memset(&val, 0, sizeof(val));
            val.id = pids[i];
            if (ioctl(fd, SNDRV_CTL_IOCTL_ELEM_READ, &val) == 0) {
                unsigned int nvals = info.count;
                if (info.type == SNDRV_CTL_ELEM_TYPE_BYTES) {
                    if (nvals > 512) nvals = 512;
                } else if (nvals > 16) {
                    nvals = 16;
                }
                size_t vpos = 0;
                if (info.type == SNDRV_CTL_ELEM_TYPE_BOOLEAN) {
                    for (unsigned int k = 0; k < nvals; k++) {
                        int n = snprintf(
                            val_buf + vpos,
                            sizeof(val_buf) - vpos,
                            "%s%d",
                            k > 0 ? "," : "",
                            val.value.integer.value[k] ? 1 : 0
                        );
                        if (n > 0 && (size_t)n < sizeof(val_buf) - vpos) vpos += (size_t)n;
                    }
                } else if (info.type == SNDRV_CTL_ELEM_TYPE_INTEGER) {
                    for (unsigned int k = 0; k < nvals; k++) {
                        int n = snprintf(
                            val_buf + vpos,
                            sizeof(val_buf) - vpos,
                            "%s%ld",
                            k > 0 ? " " : "",
                            val.value.integer.value[k]
                        );
                        if (n > 0 && (size_t)n < sizeof(val_buf) - vpos) vpos += (size_t)n;
                    }
                } else if (info.type == SNDRV_CTL_ELEM_TYPE_INTEGER64) {
                    for (unsigned int k = 0; k < nvals; k++) {
                        int n = snprintf(
                            val_buf + vpos,
                            sizeof(val_buf) - vpos,
                            "%s%lld",
                            k > 0 ? " " : "",
                            val.value.integer64.value[k]
                        );
                        if (n > 0 && (size_t)n < sizeof(val_buf) - vpos) vpos += (size_t)n;
                    }
                } else if (info.type == SNDRV_CTL_ELEM_TYPE_ENUMERATED) {
                    unsigned int sel = val.value.enumerated.item[0];
                    if (sel < enum_count) {
                        strncpy(val_buf, enum_names[sel], sizeof(val_buf) - 1);
                        val_buf[sizeof(val_buf) - 1] = '\0';
                    }
                } else if (info.type == SNDRV_CTL_ELEM_TYPE_BYTES) {
                    for (unsigned int k = 0; k < nvals; k++) {
                        int n = snprintf(
                            val_buf + vpos,
                            sizeof(val_buf) - vpos,
                            "%s%02x",
                            k > 0 ? " " : "",
                            (unsigned int)val.value.bytes.data[k]
                        );
                        if (n > 0 && (size_t)n < sizeof(val_buf) - vpos) vpos += (size_t)n;
                    }
                }
            }
        }
        sanitize_tsv_field(val_buf);

        char tlv_buf[128];
        tlv_buf[0] = '\0';
        if ((info.access & SNDRV_CTL_ELEM_ACCESS_TLV_READ) != 0 &&
            (info.type == SNDRV_CTL_ELEM_TYPE_INTEGER || info.type == SNDRV_CTL_ELEM_TYPE_INTEGER64)) {
            unsigned int tlv_raw[66];
            memset(tlv_raw, 0, sizeof(tlv_raw));
            struct snd_ctl_tlv *tlv = (struct snd_ctl_tlv *)tlv_raw;
            tlv->numid = pids[i].numid;
            tlv->length = 64 * sizeof(unsigned int);
            if (ioctl(fd, SNDRV_CTL_IOCTL_TLV_READ, tlv) == 0) {
                unsigned int tlv_type = tlv_raw[2];
                unsigned int tlv_len = tlv_raw[3];
                if (tlv_type == SNDRV_CTL_TLVT_DB_SCALE && tlv_len >= 8) {
                    int32_t min_cb = (int32_t)tlv_raw[4];
                    unsigned int step_cb = tlv_raw[5] & SNDRV_CTL_TLVD_DB_SCALE_MASK;
                    unsigned int mute = (tlv_raw[5] & SNDRV_CTL_TLVD_DB_SCALE_MUTE) ? 1U : 0U;
                    snprintf(tlv_buf, sizeof(tlv_buf), "SCALE:%d:%u:%u", min_cb, step_cb, mute);
                } else if ((tlv_type == SNDRV_CTL_TLVT_DB_MINMAX || tlv_type == SNDRV_CTL_TLVT_DB_MINMAX_MUTE) && tlv_len >= 8) {
                    int32_t min_cb = (int32_t)tlv_raw[4];
                    int32_t max_cb = (int32_t)tlv_raw[5];
                    unsigned int mute = (tlv_type == SNDRV_CTL_TLVT_DB_MINMAX_MUTE) ? 1U : 0U;
                    snprintf(tlv_buf, sizeof(tlv_buf), "MINMAX:%d:%d:%u", min_cb, max_cb, mute);
                }
            }
        }

        if (has_bounds) {
            printf(
                "%u\t%s\t%u\t0x%x\t%s\t%s\t%lld\t%lld\t%s\t%s\n",
                pids[i].numid,
                type_str,
                info.count,
                info.access,
                name,
                val_buf,
                min_val,
                max_val,
                enum_buf,
                tlv_buf
            );
        } else {
            printf(
                "%u\t%s\t%u\t0x%x\t%s\t%s\t\t\t%s\t%s\n",
                pids[i].numid,
                type_str,
                info.count,
                info.access,
                name,
                val_buf,
                enum_buf,
                tlv_buf
            );
        }
    }

    free(pids);
    close(fd);
    return 0;
}

static int parse_bool_token(const char *s) {
    if (!s || !*s) return -1;
    if (strcmp(s, "0") == 0 || strcasecmp(s, "off") == 0 || strcasecmp(s, "false") == 0) return 0;
    if (strcmp(s, "1") == 0 || strcasecmp(s, "on") == 0 || strcasecmp(s, "true") == 0) return 1;
    return -1;
}

static int parse_int_expr(const char *tok, long long cur_val, long long min_v, long long max_v, long long *out_val) {
    if (!tok || !*tok || !out_val) return 0;
    size_t len = strlen(tok);
    char tmp[64];
    if (len >= sizeof(tmp)) return 0;

    if (len >= 3 && tok[len - 2] == '%' && (tok[len - 1] == '+' || tok[len - 1] == '-')) {
        if (max_v <= min_v) return 0;
        memcpy(tmp, tok, len - 2);
        tmp[len - 2] = '\0';
        char *endp = NULL;
        long long p = strtoll(tmp, &endp, 10);
        if (endp == tmp || *endp != '\0' || p < 0 || p > 100) return 0;
        long long delta = ((max_v - min_v) * p + 50) / 100;
        *out_val = (tok[len - 1] == '+') ? (cur_val + delta) : (cur_val - delta);
        return 1;
    }

    if (len >= 2 && tok[len - 1] == '%') {
        if (max_v <= min_v) return 0;
        memcpy(tmp, tok, len - 1);
        tmp[len - 1] = '\0';
        char *endp = NULL;
        long long p = strtoll(tmp, &endp, 10);
        if (endp == tmp || *endp != '\0' || p < 0 || p > 100) return 0;
        *out_val = min_v + ((max_v - min_v) * p + 50) / 100;
        return 1;
    }

    if (len >= 2 && (tok[len - 1] == '+' || tok[len - 1] == '-')) {
        memcpy(tmp, tok, len - 1);
        tmp[len - 1] = '\0';
        char *endp = NULL;
        long long d = strtoll(tmp, &endp, 10);
        if (endp == tmp || *endp != '\0') return 0;
        *out_val = (tok[len - 1] == '+') ? (cur_val + d) : (cur_val - d);
        return 1;
    }

    char *endp = NULL;
    long long v = strtoll(tok, &endp, 10);
    if (endp == tok || *endp != '\0') return 0;
    *out_val = v;
    return 1;
}

static int set_control(int card, int target_numid, const char *target_name, int val_argc, char **val_argv) {
    char dev_path[64];
    snprintf(dev_path, sizeof(dev_path), "/dev/snd/controlC%d", card);
    int fd = open(dev_path, O_RDWR);
    if (fd < 0) {
        printf("ERR\tOPEN:%d\n", errno);
        return 1;
    }

    struct snd_ctl_elem_info info;
    memset(&info, 0, sizeof(info));
    int found = 0;

    char clean_target[128];
    clean_target[0] = '\0';
    if (target_name && target_name[0] != '\0') {
        const char *ts = target_name;
        while (*ts == ' ' || *ts == '\t') ts++;
        strncpy(clean_target, ts, sizeof(clean_target) - 1);
        clean_target[sizeof(clean_target) - 1] = '\0';
        sanitize_tsv_field(clean_target);
        trim_trailing_ws(clean_target);
    }

    if (target_numid > 0) {
        info.id.numid = (unsigned int)target_numid;
        if (ioctl(fd, SNDRV_CTL_IOCTL_ELEM_INFO, &info) == 0) {
            if (clean_target[0] == '\0') {
                found = 1;
            } else {
                char cname[sizeof(info.id.name) + 1];
                memcpy(cname, info.id.name, sizeof(info.id.name));
                cname[sizeof(info.id.name)] = '\0';
                sanitize_tsv_field(cname);
                trim_trailing_ws(cname);
                if (strcasecmp(cname, clean_target) == 0) {
                    found = 1;
                } else {
                    memset(&info, 0, sizeof(info));
                }
            }
        }
    }
    if (!found && clean_target[0] != '\0') {
        struct snd_ctl_elem_list list;
        memset(&list, 0, sizeof(list));
        if (ioctl(fd, SNDRV_CTL_IOCTL_ELEM_LIST, &list) == 0 && list.count > 0) {
            unsigned int count = list.count;
            struct snd_ctl_elem_id *pids = calloc(count, sizeof(struct snd_ctl_elem_id));
            if (pids) {
                list.offset = 0;
                list.space = count;
                list.pids = pids;
                if (ioctl(fd, SNDRV_CTL_IOCTL_ELEM_LIST, &list) == 0) {
                    struct snd_ctl_elem_info ci_fallback;
                    int has_ci_fallback = 0;
                    for (unsigned int i = 0; i < list.used; i++) {
                        struct snd_ctl_elem_info cand;
                        memset(&cand, 0, sizeof(cand));
                        cand.id = pids[i];
                        if (ioctl(fd, SNDRV_CTL_IOCTL_ELEM_INFO, &cand) == 0) {
                            char name[sizeof(cand.id.name) + 1];
                            memcpy(name, cand.id.name, sizeof(cand.id.name));
                            name[sizeof(cand.id.name)] = '\0';
                            sanitize_tsv_field(name);
                            trim_trailing_ws(name);
                            if (strcmp(name, clean_target) == 0) {
                                info = cand;
                                found = 1;
                                break;
                            }
                            if (!has_ci_fallback && strcasecmp(name, clean_target) == 0) {
                                ci_fallback = cand;
                                has_ci_fallback = 1;
                            }
                        }
                    }
                    if (!found && has_ci_fallback) {
                        info = ci_fallback;
                        found = 1;
                    }
                }
                free(pids);
            }
        }
    }

    if (!found) {
        printf("ERR\tNOT_FOUND\n");
        close(fd);
        return 2;
    }

    if ((info.access & SNDRV_CTL_ELEM_ACCESS_WRITE) == 0) {
        printf("ERR\tREAD_ONLY\n");
        close(fd);
        return 2;
    }

    if (val_argc <= 0) {
        printf("ERR\tNO_VALUE\n");
        close(fd);
        return 3;
    }

    struct snd_ctl_elem_value val;
    memset(&val, 0, sizeof(val));
    val.id = info.id;
    if ((info.access & SNDRV_CTL_ELEM_ACCESS_READ) != 0) {
        (void)ioctl(fd, SNDRV_CTL_IOCTL_ELEM_READ, &val);
    }

    unsigned int nvals = info.count;
    if (nvals == 0) nvals = 1;
    if (nvals > 16) nvals = 16;

    if (info.type == SNDRV_CTL_ELEM_TYPE_BOOLEAN ||
        info.type == SNDRV_CTL_ELEM_TYPE_INTEGER ||
        info.type == SNDRV_CTL_ELEM_TYPE_INTEGER64) {
        char tokens[16][64];
        int tok_count = 0;
        for (int a = 0; a < val_argc && tok_count < 16; a++) {
            char tmp[256];
            strncpy(tmp, val_argv[a], sizeof(tmp) - 1);
            tmp[sizeof(tmp) - 1] = '\0';
            char *saveptr = NULL;
            char *p = strtok_r(tmp, ", \t", &saveptr);
            while (p && tok_count < 16) {
                strncpy(tokens[tok_count], p, sizeof(tokens[tok_count]) - 1);
                tokens[tok_count][sizeof(tokens[tok_count]) - 1] = '\0';
                tok_count++;
                p = strtok_r(NULL, ", \t", &saveptr);
            }
        }
        if (tok_count <= 0) {
            printf("ERR\tNO_VALUE\n");
            close(fd);
            return 3;
        }
        for (unsigned int k = 0; k < nvals; k++) {
            const char *tok = (tok_count == 1) ? tokens[0] : tokens[k < (unsigned int)tok_count ? k : (unsigned int)(tok_count - 1)];
            if (info.type == SNDRV_CTL_ELEM_TYPE_BOOLEAN) {
                int bv = parse_bool_token(tok);
                if (bv < 0) {
                    printf("ERR\tINVALID_BOOL\n");
                    close(fd);
                    return 3;
                }
                val.value.integer.value[k] = bv;
            } else if (info.type == SNDRV_CTL_ELEM_TYPE_INTEGER) {
                long long v = 0;
                if (!parse_int_expr(tok, val.value.integer.value[k], info.value.integer.min, info.value.integer.max, &v)) {
                    printf("ERR\tINVALID_INT\n");
                    close(fd);
                    return 3;
                }
                if (v < info.value.integer.min || v > info.value.integer.max) {
                    printf("ERR\tOUT_OF_RANGE\n");
                    close(fd);
                    return 3;
                }
                val.value.integer.value[k] = (long)v;
            } else {
                long long v = 0;
                if (!parse_int_expr(tok, val.value.integer64.value[k], info.value.integer64.min, info.value.integer64.max, &v)) {
                    printf("ERR\tINVALID_INT\n");
                    close(fd);
                    return 3;
                }
                if (v < info.value.integer64.min || v > info.value.integer64.max) {
                    printf("ERR\tOUT_OF_RANGE\n");
                    close(fd);
                    return 3;
                }
                val.value.integer64.value[k] = v;
            }
        }
    } else if (info.type == SNDRV_CTL_ELEM_TYPE_BYTES) {
        if (info.count == 0 || info.count > 512) {
            printf("ERR\tTOO_MANY_BYTES\n");
            close(fd);
            return 4;
        }
        unsigned char parsed[512];
        unsigned int tok_count = 0;
        for (int a = 0; a < val_argc; a++) {
            char tmp[2048];
            strncpy(tmp, val_argv[a], sizeof(tmp) - 1);
            tmp[sizeof(tmp) - 1] = '\0';
            char *saveptr = NULL;
            char *p = strtok_r(tmp, ", \t", &saveptr);
            while (p) {
                if (tok_count >= info.count) {
                    printf("ERR\tOUT_OF_RANGE\n");
                    close(fd);
                    return 3;
                }
                const char *s = p;
                if (s[0] == '0' && (s[1] == 'x' || s[1] == 'X')) s += 2;
                char *endp = NULL;
                unsigned long b = strtoul(s, &endp, 16);
                if (endp == s || *endp != '\0' || b > 0xFFUL) {
                    printf("ERR\tINVALID_BYTE\n");
                    close(fd);
                    return 3;
                }
                parsed[tok_count++] = (unsigned char)b;
                p = strtok_r(NULL, ", \t", &saveptr);
            }
        }
        if (tok_count == 0) {
            printf("ERR\tNO_VALUE\n");
            close(fd);
            return 3;
        }
        for (unsigned int k = 0; k < tok_count; k++) {
            val.value.bytes.data[k] = parsed[k];
        }
    } else if (info.type == SNDRV_CTL_ELEM_TYPE_ENUMERATED) {
        unsigned int items = info.value.enumerated.items;
        if (items == 0) {
            printf("ERR\tEMPTY_ENUM\n");
            close(fd);
            return 3;
        }
        char joined[256];
        joined[0] = '\0';
        size_t pos = 0;
        for (int a = 0; a < val_argc; a++) {
            int n = snprintf(joined + pos, sizeof(joined) - pos, "%s%s", a > 0 ? " " : "", val_argv[a]);
            if (n > 0 && (size_t)n < sizeof(joined) - pos) pos += (size_t)n;
        }
        trim_trailing_ws(joined);
        char *jstart = joined;
        while (*jstart == ' ' || *jstart == '\t') jstart++;
        int sel_idx = -1;
        for (unsigned int e = 0; e < items; e++) {
            struct snd_ctl_elem_info ei;
            memset(&ei, 0, sizeof(ei));
            ei.id = info.id;
            ei.value.enumerated.item = e;
            if (ioctl(fd, SNDRV_CTL_IOCTL_ELEM_INFO, &ei) == 0) {
                char ename[65];
                memcpy(ename, ei.value.enumerated.name, 64);
                ename[64] = '\0';
                sanitize_enum_field(ename);
                trim_trailing_ws(ename);
                char *estart = ename;
                while (*estart == ' ' || *estart == '\t') estart++;
                if (strcasecmp(estart, jstart) == 0) {
                    sel_idx = (int)e;
                    break;
                }
            }
        }
        if (sel_idx < 0) {
            char *endp = NULL;
            long idx = strtol(jstart, &endp, 10);
            if (endp != jstart && *endp == '\0' && idx >= 0 && (unsigned int)idx < items) {
                sel_idx = (int)idx;
            }
        }
        if (sel_idx < 0) {
            printf("ERR\tINVALID_ENUM\n");
            close(fd);
            return 3;
        }
        for (unsigned int k = 0; k < nvals; k++) {
            val.value.enumerated.item[k] = (unsigned int)sel_idx;
        }
    } else {
        printf("ERR\tUNSUPPORTED_TYPE\n");
        close(fd);
        return 4;
    }

    if (ioctl(fd, SNDRV_CTL_IOCTL_ELEM_WRITE, &val) < 0) {
        printf("ERR\tIOCTL_WRITE:%d\n", errno);
        close(fd);
        return 5;
    }

    struct snd_ctl_elem_value rval;
    memset(&rval, 0, sizeof(rval));
    rval.id = info.id;
    char out_buf[1600];
    out_buf[0] = '\0';
    if ((info.access & SNDRV_CTL_ELEM_ACCESS_READ) != 0 &&
        ioctl(fd, SNDRV_CTL_IOCTL_ELEM_READ, &rval) == 0) {
        size_t vpos = 0;
        if (info.type == SNDRV_CTL_ELEM_TYPE_BOOLEAN) {
            for (unsigned int k = 0; k < nvals; k++) {
                int n = snprintf(out_buf + vpos, sizeof(out_buf) - vpos, "%s%d", k > 0 ? "," : "", rval.value.integer.value[k] ? 1 : 0);
                if (n > 0 && (size_t)n < sizeof(out_buf) - vpos) vpos += (size_t)n;
            }
        } else if (info.type == SNDRV_CTL_ELEM_TYPE_INTEGER) {
            for (unsigned int k = 0; k < nvals; k++) {
                int n = snprintf(out_buf + vpos, sizeof(out_buf) - vpos, "%s%ld", k > 0 ? " " : "", rval.value.integer.value[k]);
                if (n > 0 && (size_t)n < sizeof(out_buf) - vpos) vpos += (size_t)n;
            }
        } else if (info.type == SNDRV_CTL_ELEM_TYPE_INTEGER64) {
            for (unsigned int k = 0; k < nvals; k++) {
                int n = snprintf(out_buf + vpos, sizeof(out_buf) - vpos, "%s%lld", k > 0 ? " " : "", rval.value.integer64.value[k]);
                if (n > 0 && (size_t)n < sizeof(out_buf) - vpos) vpos += (size_t)n;
            }
        } else if (info.type == SNDRV_CTL_ELEM_TYPE_BYTES) {
            unsigned int nbytes = info.count > 512 ? 512 : info.count;
            for (unsigned int k = 0; k < nbytes; k++) {
                int n = snprintf(out_buf + vpos, sizeof(out_buf) - vpos, "%s%02x", k > 0 ? " " : "", (unsigned int)rval.value.bytes.data[k]);
                if (n > 0 && (size_t)n < sizeof(out_buf) - vpos) vpos += (size_t)n;
            }
        } else if (info.type == SNDRV_CTL_ELEM_TYPE_ENUMERATED) {
            struct snd_ctl_elem_info ei;
            memset(&ei, 0, sizeof(ei));
            ei.id = info.id;
            ei.value.enumerated.item = rval.value.enumerated.item[0];
            if (ioctl(fd, SNDRV_CTL_IOCTL_ELEM_INFO, &ei) == 0) {
                strncpy(out_buf, ei.value.enumerated.name, sizeof(out_buf) - 1);
                out_buf[sizeof(out_buf) - 1] = '\0';
            }
        }
    }
    sanitize_tsv_field(out_buf);
    printf("OK\t%u\t%s\n", info.id.numid, out_buf);
    close(fd);
    return 0;
}

int main(int argc, char **argv) {
    int filter_card = -1;
    int ctl_mode = 0;
    int set_mode = 0;
    int target_numid = -1;
    const char *target_name = NULL;
    char *val_argv[64];
    int val_argc = 0;

    for (int i = 1; i < argc; i++) {
        if (strcmp(argv[i], "--card") == 0 && i + 1 < argc) {
            filter_card = atoi(argv[++i]);
        } else if (strcmp(argv[i], "--ctl") == 0) {
            ctl_mode = 1;
        } else if (strcmp(argv[i], "--set") == 0) {
            set_mode = 1;
        } else if (strcmp(argv[i], "--id") == 0 && i + 1 < argc) {
            target_numid = atoi(argv[++i]);
        } else if (strcmp(argv[i], "--name") == 0 && i + 1 < argc) {
            target_name = argv[++i];
        } else if (val_argc < 64) {
            val_argv[val_argc++] = argv[i];
        }
    }

    if (set_mode) {
        return set_control(filter_card >= 0 ? filter_card : 0, target_numid, target_name, val_argc, val_argv);
    }

    if (ctl_mode) {
        return probe_controls(filter_card >= 0 ? filter_card : 0);
    }

    FILE *fp = fopen("/proc/asound/pcm", "r");
    if (!fp) {
        fprintf(stderr, "open /proc/asound/pcm failed: %d\n", errno);
        return 1;
    }

    char line[512];
    while (fgets(line, sizeof(line), fp) != NULL) {
        if (strstr(line, "playback") == NULL) continue;

        int card = -1;
        int device = -1;
        if (sscanf(line, "%d-%d:", &card, &device) != 2) continue;
        if (filter_card >= 0 && card != filter_card) continue;

        char *colon = strchr(line, ':');
        if (!colon) continue;
        char *name_start = colon + 1;
        while (*name_start == ' ' || *name_start == '\t') name_start++;

        char *next_colon = strchr(name_start, ':');
        char pcm_name[192];
        if (next_colon && next_colon > name_start) {
            size_t len = (size_t)(next_colon - name_start);
            if (len >= sizeof(pcm_name)) len = sizeof(pcm_name) - 1;
            memcpy(pcm_name, name_start, len);
            pcm_name[len] = '\0';
        } else {
            strncpy(pcm_name, name_start, sizeof(pcm_name) - 1);
            pcm_name[sizeof(pcm_name) - 1] = '\0';
        }
        trim_trailing_ws(pcm_name);
        sanitize_tsv_field(pcm_name);

        probe_pcm(card, device, pcm_name);
    }

    fclose(fp);
    return 0;
}
