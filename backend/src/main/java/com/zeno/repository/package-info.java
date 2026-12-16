/**
 * Spring Data JPA repositories. All queries that touch user-owned data are
 * written so ownership is part of the lookup (for example
 * {@code findByIdAndUserId}), which prevents IDOR vulnerabilities by design.
 */
package com.zeno.repository;
