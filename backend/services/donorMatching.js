const User = require('../models/User');
const EmergencyRequest = require('../models/EmergencyRequest');
const EmergencyResponse = require('../models/EmergencyResponse');
const notificationService = require('./notificationService');
const { calculateDistanceMeters } = require('./locationService');
const { getCooldownCutoffDate } = require('./cooldownService');

const RADIUS_STAGES_METERS = [5000, 10000, 20000, 30000];
const MAX_DONORS_PER_BATCH = 10;
const MAX_TOTAL_NOTIFIED = 30;
const STALE_LOCATION_DAYS = 7;
const COMMITTED_STATUSES = ['ACCEPTED', 'TRAVELLING', 'ARRIVED', 'DONATED', 'COMPLETED'];
const ACTIVE_PENDING_STATUSES = ['NOTIFIED', 'VIEWED'];

/**
 * Validate GeoJSON [lng, lat] coordinates (rejects missing, out-of-range, and [0, 0])
 */
function hasValidCoordinates(location) {
  if (!location || !Array.isArray(location.coordinates) || location.coordinates.length !== 2) {
    return false;
  }
  const [lng, lat] = location.coordinates;
  if (typeof lng !== 'number' || typeof lat !== 'number' || !Number.isFinite(lng) || !Number.isFinite(lat)) {
    return false;
  }
  if (lng === 0 && lat === 0) return false;
  return lng >= -180 && lng <= 180 && lat >= -90 && lat <= 90;
}

/**
 * Transfusion compatibility matrix (Donor -> Recipient)
 */
function getCompatibleDonorBloodGroups(recipientGroup) {
  switch (recipientGroup) {
    case 'O-':
      return ['O-'];
    case 'O+':
      return ['O+', 'O-'];
    case 'A-':
      return ['A-', 'O-'];
    case 'A+':
      return ['A+', 'A-', 'O+', 'O-'];
    case 'B-':
      return ['B-', 'O-'];
    case 'B+':
      return ['B+', 'B-', 'O+', 'O-'];
    case 'AB-':
      return ['AB-', 'A-', 'B-', 'O-'];
    case 'AB+':
      return ['AB+', 'AB-', 'A+', 'A-', 'B+', 'B-', 'O+', 'O-'];
    default:
      return [recipientGroup];
  }
}

/**
 * Progressive matching engine for an Emergency SOS request
 */
async function findMatchingDonors(emergencyId, stageIndex = 0, options = {}) {
  try {
    const { onlyIfUnderTarget = false } = options;
    const emergency = await EmergencyRequest.findById(emergencyId);
    if (!emergency) {
      console.warn(`[MATCHING] Emergency ${emergencyId} not found`);
      return { count: 0, matched: [] };
    }

    // Count all committed donor responses (not just ACCEPTED, so TRAVELLING/ARRIVED/DONATED stay counted)
    const existingResponses = await EmergencyResponse.find({ requestId: emergency._id }).select('donorId status');
    const committedCount = existingResponses.filter((r) => COMMITTED_STATUSES.includes(r.status)).length;
    const pendingCount = existingResponses.filter((r) => ACTIVE_PENDING_STATUSES.includes(r.status)).length;
    const totalNotifiedCount = existingResponses.length;
    const requiredUnits = emergency.unitsRequired || emergency.unitsNeeded || 1;

    // Stop matching if fully fulfilled, cancelled, expired, or completed
    if (
      emergency.isFulfilled ||
      committedCount >= requiredUnits ||
      ['CANCELLED', 'EXPIRED', 'COMPLETED', 'DONATION_COMPLETED'].includes(emergency.status)
    ) {
      console.log(`[MATCHING] Emergency ${emergencyId} is resolved (${committedCount}/${requiredUnits} committed, status: ${emergency.status}). Halting matching.`);
      return { count: 0, matched: [], status: emergency.status, acceptedCount: committedCount, requiredUnits };
    }

    // Guard against over-notifying on DECLINED re-expansion
    if (totalNotifiedCount >= MAX_TOTAL_NOTIFIED) {
      console.log(`[MATCHING] Emergency ${emergencyId} hit max notified cap (${totalNotifiedCount}/${MAX_TOTAL_NOTIFIED}). Halting matching.`);
      return { count: 0, matched: [], capped: true, totalNotifiedCount };
    }

    if (onlyIfUnderTarget && (committedCount + pendingCount) >= requiredUnits * 2) {
      console.log(`[MATCHING] Emergency ${emergencyId} still has enough active candidates (${committedCount} committed, ${pendingCount} pending, ${requiredUnits} required). Skipping expansion.`);
      return { count: 0, matched: [], skipped: true, committedCount, pendingCount, requiredUnits };
    }

    const remainingBatchBudget = Math.min(MAX_DONORS_PER_BATCH, MAX_TOTAL_NOTIFIED - totalNotifiedCount);

    // Determine target coordinates [lng, lat]: Prefer valid hospitalLocation, fallback to valid requestLocation
    let coordinates = null;
    if (hasValidCoordinates(emergency.hospitalLocation)) {
      coordinates = emergency.hospitalLocation.coordinates;
    } else if (hasValidCoordinates(emergency.requestLocation)) {
      coordinates = emergency.requestLocation.coordinates;
    }

    const compatibleGroups = getCompatibleDonorBloodGroups(emergency.bloodGroup);
    const radiusMeters = RADIUS_STAGES_METERS[stageIndex] || emergency.searchRadiusMeters || 10000;

    // Exclude donors already notified for this emergency
    const excludedDonorIds = existingResponses.map((r) => r.donorId);

    // 1. Exclude requester by ID
    if (emergency.requester) {
      excludedDonorIds.push(emergency.requester);
    }

    // 2. Exclude requester by Email (postedBy)
    if (emergency.postedBy && emergency.postedBy.includes('@')) {
      const creatorByEmail = await User.findOne({ email: emergency.postedBy.toLowerCase().trim() }).select('_id');
      if (creatorByEmail && !excludedDonorIds.some((id) => id.toString() === creatorByEmail._id.toString())) {
        excludedDonorIds.push(creatorByEmail._id);
      }
    }

    // 3. Exclude requester by Contact Phone Number
    if (emergency.contactNumber) {
      const cleanDigits = emergency.contactNumber.replace(/[^0-9]/g, '');
      if (cleanDigits.length >= 10) {
        const creatorByPhone = await User.findOne({ mobile: { $regex: cleanDigits.slice(-10) } }).select('_id');
        if (creatorByPhone && !excludedDonorIds.some((id) => id.toString() === creatorByPhone._id.toString())) {
          excludedDonorIds.push(creatorByPhone._id);
        }
      }
    }

    let candidates = [];
    let usedCityFallback = false;
    const cooldownCutoff = getCooldownCutoffDate();
    const staleLocationCutoff = new Date(Date.now() - STALE_LOCATION_DAYS * 24 * 60 * 60 * 1000);

    const eligibilityBaseQuery = {
      _id: { $nin: excludedDonorIds },
      isDeleted: { $ne: true },
      isAvailable: true,
      accountStatus: 'ACTIVE',
      bloodGroup: { $in: compatibleGroups },
      $or: [
        { lastDonationDate: null },
        { lastDonationDate: { $lte: cooldownCutoff } }
      ]
    };

    if (coordinates) {
      const [lng, lat] = coordinates;
      // 1. Geospatial search via MongoDB $geoNear with Trust, Account, Deleted & 90-Day Cooldown enforcement
      candidates = await User.aggregate([
        {
          $geoNear: {
            near: {
              type: 'Point',
              coordinates: [lng, lat]
            },
            distanceField: 'distanceMeters',
            maxDistance: radiusMeters,
            spherical: true,
            query: eligibilityBaseQuery
          }
        },
        {
          $addFields: {
            // 1. 3-tier compatibility rank: direct match (3) > compatible non-O- (2) > universal O- for non-O- patient (1)
            compatibilityRank: {
              $cond: [
                { $eq: ['$bloodGroup', emergency.bloodGroup] },
                3,
                {
                  $cond: [
                    { $eq: ['$bloodGroup', 'O-'] },
                    1,
                    2
                  ]
                }
              ]
            },
            // 2. Verification rank (includes IDENTITY_VERIFIED)
            verificationRank: {
              $switch: {
                branches: [
                  { case: { $eq: ['$verificationStatus', 'DONOR_VERIFIED'] }, then: 4 },
                  { case: { $eq: ['$verificationStatus', 'IDENTITY_VERIFIED'] }, then: 3 },
                  { case: { $eq: ['$verificationStatus', 'PHONE_VERIFIED'] }, then: 2 }
                ],
                default: 1
              }
            }
          }
        },
        {
          $sort: {
            compatibilityRank: -1,
            distanceMeters: 1,
            verificationRank: -1,
            locationUpdatedAt: -1,
            lastActiveAt: -1
          }
        },
        {
          $limit: remainingBatchBudget
        }
      ]);
    } else if (emergency.cityId) {
      // No valid GPS coordinates on request: match by cityId
      usedCityFallback = true;
      candidates = await User.find({
        ...eligibilityBaseQuery,
        cityId: emergency.cityId
      })
        .sort({ lastActiveAt: -1, updatedAt: -1 })
        .limit(remainingBatchBudget);
    }

    if (!candidates || candidates.length === 0) {
      if (coordinates) {
        console.log(`[MATCHING] Stage ${stageIndex + 1} (${radiusMeters / 1000} km): 0 donors found for ${emergency.bloodGroup}.`);
        if (stageIndex < RADIUS_STAGES_METERS.length - 1) {
          // Expand to next stage radius
          return findMatchingDonors(emergencyId, stageIndex + 1, options);
        }

        // GPS-safe cityId fallback: ONLY after 30 km sweep finds 0, and ONLY for donors with missing/zero/stale (>7d) GPS
        if (emergency.cityId) {
          candidates = await User.find({
            _id: { $nin: excludedDonorIds },
            isDeleted: { $ne: true },
            isAvailable: true,
            accountStatus: 'ACTIVE',
            bloodGroup: { $in: compatibleGroups },
            cityId: emergency.cityId,
            $and: [
              {
                $or: [
                  { lastDonationDate: null },
                  { lastDonationDate: { $lte: cooldownCutoff } }
                ]
              },
              {
                $or: [
                  { location: { $exists: false } },
                  { 'location.coordinates': { $size: 0 } },
                  { 'location.coordinates': [0, 0] },
                  { locationUpdatedAt: null },
                  { locationUpdatedAt: { $lte: staleLocationCutoff } }
                ]
              }
            ]
          })
            .sort({ lastActiveAt: -1, updatedAt: -1 })
            .limit(remainingBatchBudget);

          if (candidates.length > 0) {
            usedCityFallback = true;
            console.log(`[MATCHING] GPS-safe cityId fallback found ${candidates.length} donor(s) with missing/stale GPS for Emergency ${emergencyId}.`);
          }
        }
      }

      if (!candidates || candidates.length === 0) {
        await EmergencyRequest.findByIdAndUpdate(emergencyId, {
          status: totalNotifiedCount > 0 ? 'DONORS_NOTIFIED' : 'NO_DONOR_FOUND'
        });
        return { count: 0, matched: [], radiusMeters };
      }
    }

    console.log(`[MATCHING] Found ${candidates.length} candidate donors for Emergency ${emergencyId} (${usedCityFallback ? 'cityId fallback' : `${radiusMeters / 1000} km radius`}).`);

    // Record response objects atomically & dispatch FCM notifications
    const notifiedDonors = [];
    const dispatchPromises = [];
    for (const donor of candidates) {
      try {
        await EmergencyResponse.updateOne(
          { requestId: emergency._id, donorId: donor._id },
          { $setOnInsert: { status: 'NOTIFIED', notifiedAt: new Date() } },
          { upsert: true }
        );

        notifiedDonors.push({
          id: donor._id,
          name: donor.name,
          bloodGroup: donor.bloodGroup,
          distanceMeters: donor.distanceMeters || 0,
          verificationStatus: donor.verificationStatus || 'UNVERIFIED'
        });

        // Send FCM notification
        dispatchPromises.push(notificationService.sendEmergencyNotification(donor._id, emergency));
      } catch (dupErr) {
        // Ignore duplicate index errors
      }
    }

    if (dispatchPromises.length > 0) {
      Promise.allSettled(dispatchPromises).then((results) => {
        const failed = results.filter((r) => r.status === 'rejected');
        if (failed.length > 0) {
          console.warn(`[MATCHING] ${failed.length} notification dispatch(es) failed for Emergency ${emergencyId}`);
        }
      });
    }

    // Update emergency status if still in searching state
    if (emergency.status === 'SEARCHING' || emergency.status === 'REQUESTED' || emergency.status === 'NO_DONOR_FOUND') {
      await EmergencyRequest.findByIdAndUpdate(emergencyId, {
        status: 'DONORS_NOTIFIED',
        searchRadiusMeters: radiusMeters
      });
    }

    return {
      count: notifiedDonors.length,
      matched: notifiedDonors,
      radiusMeters,
      usedCityFallback
    };
  } catch (err) {
    console.error('❌ Error in findMatchingDonors:', err.message);
    return { count: 0, error: err.message };
  }
}

module.exports = {
  findMatchingDonors,
  getCompatibleDonorBloodGroups,
  RADIUS_STAGES_METERS,
  MAX_TOTAL_NOTIFIED
};
