package com.crp.inventory.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.Table;
import org.hibernate.annotations.DynamicUpdate;

import java.time.Instant;

/**
 * A donation listing, e.g. "30 kg of cooked rice" from a college canteen.
 *
 * IMPORTANT DESIGN DECISION - stock is never written through normal JPA saves
 * ---------------------------------------------------------------------------
 * totalQuantity, availableQuantity, reservedQuantity and withdrawn have getters but NO SETTERS.
 * They are set once when the donation is created (initializeStock) and afterwards changed only by the
 * explicit atomic SQL statements in DonationRepository (reserveStock, confirmReservedStock, ...).
 *
 * This prevents the classic "lost update" bug: Thread A loads a donation (available = 10),
 * thread B reserves 3 (available = 7 in the DB), then thread A saves its stale copy and
 * overwrites the stock back to 10.
 *
 * @DynamicUpdate adds a second safety net: Hibernate writes only the columns that actually changed
 * (for example the title in an "edit donation" call) and leaves the stock columns untouched.
 */
@Entity
@Table(name = "donations", indexes = {
        @Index(name = "idx_donation_category", columnList = "category"),
        @Index(name = "idx_donation_city_area", columnList = "city, area"),
        @Index(name = "idx_donation_collection_deadline", columnList = "collection_deadline")
})
@DynamicUpdate
public class Donation {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, length = 150)
    private String title;

    @Column(length = 1000)
    private String description;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 30)
    private DonationCategory category;

    // ---- donor information ----
    @Column(name = "donor_name", nullable = false, length = 100)
    private String donorName;

    @Column(name = "donor_email", nullable = false, length = 150)
    private String donorEmail;

    @Column(name = "donor_phone", length = 20)
    private String donorPhone;

    // ---- stock (see class comment: no setters; changed only by atomic SQL) ----
    /** Unit of measure, e.g. "kg", "meal packets", "books". */
    @Column(nullable = false, length = 30)
    private String unit;

    @Column(name = "total_quantity", nullable = false)
    private int totalQuantity;

    @Column(name = "available_quantity", nullable = false)
    private int availableQuantity;

    @Column(name = "reserved_quantity", nullable = false)
    private int reservedQuantity;

    @Column(nullable = false)
    private boolean withdrawn;

    // ---- pickup location (kept deliberately simple: no GIS) ----
    @Column(nullable = false, length = 100)
    private String city;

    @Column(nullable = false, length = 100)
    private String area;

    @Column(name = "address_line", length = 255)
    private String addressLine;

    private Double latitude;

    private Double longitude;

    // ---- time information ----
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    /** When the goods spoil / become unusable. Mandatory for FOOD, optional otherwise. */
    @Column(name = "expiry_date")
    private Instant expiryDate;

    /** Last moment at which the goods can be collected. */
    @Column(name = "collection_deadline", nullable = false)
    private Instant collectionDeadline;

    /** Required by JPA. */
    public Donation() {
    }

    /** Sets the initial stock. Called once when a donation is created. */
    public void initializeStock(int quantity) {
        this.totalQuantity = quantity;
        this.availableQuantity = quantity;
        this.reservedQuantity = 0;
        this.withdrawn = false;
    }

    /** True if the donation can no longer be collected at the given moment. */
    public boolean isExpiredAt(Instant now) {
        boolean deadlinePassed = !collectionDeadline.isAfter(now);
        boolean goodsExpired = expiryDate != null && !expiryDate.isAfter(now);
        return deadlinePassed || goodsExpired;
    }

    /** Derives the client-facing status (see {@link DonationStatus}). */
    public DonationStatus statusAt(Instant now) {
        if (withdrawn) {
            return DonationStatus.WITHDRAWN;
        }
        if (isExpiredAt(now)) {
            return DonationStatus.EXPIRED;
        }
        if (availableQuantity == 0) {
            return DonationStatus.FULLY_RESERVED;
        }
        return DonationStatus.AVAILABLE;
    }

    // ---- getters / setters (no setters for stock columns) ----
    public Long getId() { return id; }
    public String getTitle() { return title; }
    public void setTitle(String title) { this.title = title; }
    public String getDescription() { return description; }
    public void setDescription(String description) { this.description = description; }
    public DonationCategory getCategory() { return category; }
    public void setCategory(DonationCategory category) { this.category = category; }
    public String getDonorName() { return donorName; }
    public void setDonorName(String donorName) { this.donorName = donorName; }
    public String getDonorEmail() { return donorEmail; }
    public void setDonorEmail(String donorEmail) { this.donorEmail = donorEmail; }
    public String getDonorPhone() { return donorPhone; }
    public void setDonorPhone(String donorPhone) { this.donorPhone = donorPhone; }
    public String getUnit() { return unit; }
    public void setUnit(String unit) { this.unit = unit; }
    public int getTotalQuantity() { return totalQuantity; }
    public int getAvailableQuantity() { return availableQuantity; }
    public int getReservedQuantity() { return reservedQuantity; }
    public boolean isWithdrawn() { return withdrawn; }
    public String getCity() { return city; }
    public void setCity(String city) { this.city = city; }
    public String getArea() { return area; }
    public void setArea(String area) { this.area = area; }
    public String getAddressLine() { return addressLine; }
    public void setAddressLine(String addressLine) { this.addressLine = addressLine; }
    public Double getLatitude() { return latitude; }
    public void setLatitude(Double latitude) { this.latitude = latitude; }
    public Double getLongitude() { return longitude; }
    public void setLongitude(Double longitude) { this.longitude = longitude; }
    public Instant getCreatedAt() { return createdAt; }
    public void setCreatedAt(Instant createdAt) { this.createdAt = createdAt; }
    public Instant getExpiryDate() { return expiryDate; }
    public void setExpiryDate(Instant expiryDate) { this.expiryDate = expiryDate; }
    public Instant getCollectionDeadline() { return collectionDeadline; }
    public void setCollectionDeadline(Instant collectionDeadline) { this.collectionDeadline = collectionDeadline; }
}
