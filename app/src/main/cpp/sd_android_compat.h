// GENESIS picture engine (Update 31): stable-diffusion.cpp contains an optional helper that starts an external
// ffmpeg program. GENESIS never lets the picture engine start other programs, and posix_spawn does not exist
// before Android 9 (API 28). This header is force-included into the engine build: every spawn call fails with
// ENOSYS, so that helper reports "not available" and nothing is ever executed.
#pragma once
#if defined(__ANDROID__)
#include <errno.h>
#include <spawn.h>
#include <sys/types.h>
static inline int genesis_no_spawn(pid_t* pid, const char* path, const posix_spawn_file_actions_t* actions,
                                   const posix_spawnattr_t* attr, char* const argv[], char* const env[]) {
    (void)pid; (void)path; (void)actions; (void)attr; (void)argv; (void)env; return ENOSYS;
}
static inline int genesis_no_actions(posix_spawn_file_actions_t* a) { if (a) *a = 0; return 0; }
static inline int genesis_no_dup2(posix_spawn_file_actions_t* a, int from, int to) { (void)a; (void)from; (void)to; return 0; }
#define posix_spawn genesis_no_spawn
#define posix_spawnp genesis_no_spawn
#define posix_spawn_file_actions_init genesis_no_actions
#define posix_spawn_file_actions_destroy genesis_no_actions
#define posix_spawn_file_actions_adddup2 genesis_no_dup2
#endif
