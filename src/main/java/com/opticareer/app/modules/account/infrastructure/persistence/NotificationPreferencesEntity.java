package com.opticareer.app.modules.account.infrastructure.persistence;

import com.opticareer.app.platform.persistence.JpaAudit;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.util.UUID;

@Entity
@Table(name = "notification_preferences", schema = "account")
public class NotificationPreferencesEntity extends JpaAudit {

    @Id
    @Column(name = "user_id")
    public UUID userId;

    @Column(name = "weekly_tips", nullable = false)
    public boolean weeklyTips = true;

    @Column(name = "job_alerts", nullable = false)
    public boolean jobAlerts = true;

    @Column(name = "product_updates", nullable = false)
    public boolean productUpdates = false;

    @Column(name = "account_billing", nullable = false)
    public boolean accountBilling = true;
}
