package org.pi.repository

import jakarta.persistence.*
import java.time.Instant

@Entity
@Table(name = "password_reset_tokens")
class PasswordResetJPA {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    var id: Long = 0
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id")
    lateinit var user: UserJPA
    @Column(nullable = false, unique = true, length = 64)
    var tokenHash: String = ""
    @Column(nullable = false)
    var expiresAt: Instant = Instant.now()
    var usedAt: Instant? = null
}
