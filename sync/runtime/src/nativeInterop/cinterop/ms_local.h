/*
 * Copyright 2026 The MediaSync Authors
 * SPDX-License-Identifier: Apache-2.0
 */
#ifndef MS_LOCAL_H
#define MS_LOCAL_H

#include <ifaddrs.h>
#include <net/if.h>
#include <netinet/in.h>
#include <stdint.h>
#include <string.h>
#include <sys/socket.h>

/**
 * 1 when [address] (an IPv4 address, its bytes in memory order) is on the subnet of an up, non-loopback `en*`
 * interface (the phone's own address included), else 0: a receiver's address is never this phone's own. getifaddrs is not in Kotlin/Native's platform.posix set, so this wrapper does the walk.
 */
static inline int ms_is_local_wifi_ipv4(uint32_t address) {
    struct ifaddrs *list = NULL;
    if (getifaddrs(&list) != 0) return 0;
    int found = 0;
    for (struct ifaddrs *entry = list; entry != NULL && !found; entry = entry->ifa_next) {
        if (entry->ifa_addr == NULL || entry->ifa_addr->sa_family != AF_INET) continue;
        if ((entry->ifa_flags & IFF_UP) == 0 || (entry->ifa_flags & IFF_LOOPBACK) != 0) continue;
        if (strncmp(entry->ifa_name, "en", 2) != 0) continue;
        if (entry->ifa_netmask == NULL) continue;
        uint32_t own = ((struct sockaddr_in *)entry->ifa_addr)->sin_addr.s_addr;
        uint32_t mask = ((struct sockaddr_in *)entry->ifa_netmask)->sin_addr.s_addr;
        if ((own & mask) == (address & mask)) found = 1;
    }
    freeifaddrs(list);
    return found;
}

#endif /* MS_LOCAL_H */
