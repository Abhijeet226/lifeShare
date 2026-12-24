const express = require('express');
const router = express.Router();
const User = require('../models/User');
const EmergencyRequest = require('../models/EmergencyRequest');
const DonationHistory = require('../models/DonationHistory');
const BloodBank = require('../models/BloodBank');
const Hospital = require('../models/Hospital');
const City = require('../models/City');

const TERMINAL_EMERGENCY_STATUSES = [
  'FULFILLED',
  'DONATION_COMPLETED',
  'COMPLETED',
  'CANCELLED',
  'EXPIRED',
  'NO_DONOR_FOUND'
];

// GET /api/stats/summary - Public live platform metrics for dashboard cards
router.get('/summary', async (req, res) => {
  try {
    const [
      totalDonors,
      activeDonors,
      activeEmergencies,
      fulfilledEmergencies,
      verifiedDonations,
      bloodBanksCount,
      hospitalsCount,
      districtsCount
    ] = await Promise.all([
      User.countDocuments({ accountStatus: 'ACTIVE', role: 'DONOR' }),
      User.countDocuments({ accountStatus: 'ACTIVE', role: 'DONOR', isAvailable: true }),
      EmergencyRequest.countDocuments({
        isFulfilled: false,
        status: { $nin: TERMINAL_EMERGENCY_STATUSES }
      }),
      EmergencyRequest.countDocuments({
        $or: [
          { isFulfilled: true },
          { status: { $in: ['FULFILLED', 'DONATION_COMPLETED', 'COMPLETED'] } }
        ]
      }),
      DonationHistory.countDocuments({ status: 'VERIFIED' }),
      BloodBank.countDocuments({}),
      Hospital.countDocuments({}),
      City.countDocuments({})
    ]);

    res.json({
      success: true,
      stats: {
        totalDonors,
        activeDonors,
        activeEmergencies,
        fulfilledEmergencies,
        verifiedDonations,
        bloodBanksCount,
        hospitalsCount,
        districtsCount,
        updatedAt: new Date().toISOString()
      }
    });
  } catch (err) {
    res.status(500).json({ success: false, message: err.message });
  }
});

module.exports = router;
