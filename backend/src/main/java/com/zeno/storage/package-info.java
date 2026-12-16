/**
 * Filesystem storage layer for uploaded websites: isolated per-user/project
 * directories, ZIP inspection, safe extraction (Zip Slip / ZIP bomb protection)
 * and path resolution that can never escape a website root.
 */
package com.zeno.storage;
