/**
 * LifeShare V2 — Comprehensive Backend E2E & Edge-Case Test Suite
 *
 * Tests against the real Express app (without binding the default port) and
 * MongoDB Atlas using uniquely tagged temp documents that are ALWAYS deleted
 * in `finally` so production data stays spotless.
 *
 * Run: node backend/tests/e2e_full_suite.js
 */

const assert = require('assert');
const http = require('http');
const path = require('path');

require(path.resolve(__dirname, '../node_modules/dotenv')).config({
  path: path.resolve(__dirname, '../.env')
});

const express = require(path.resolve(__dirname, '../node_modules/express'));
const cors = require(path.resolve(__dirname, '../node_modules/cors'));
const mongoose = require(path.resolve(__dirname, '../node_modules/mongoose'));
const jwt = require(path.resolve(__dirname, '../node_modules/jsonwebtoken'));

const User = require('../models/User');
const EmergencyRequest = require('../models/EmergencyRequest');
const EmergencyResponse = require('../models/EmergencyResponse');
const Notification = require('../models/Notification');
const ChatMessage = require('../models/ChatMessage');
const DeviceToken = require('../models/DeviceToken');
const BloodCamp = require('../models/BloodCamp');
const DonationHistory = require('../models/DonationHistory');
const Hospital = require('../models/Hospital');
const { handleUserLifecycleChange } = require('../services/userLifecycleService');

const authRoutes = require('../routes/auth');
const userRoutes = require('../routes/users');
const emergencyRoutes = require('../routes/emergencies');
const notificationRoutes = require('../routes/notifications');
const adminRoutes = require('../routes/admin');
const statsRoutes = require('../routes/stats');
const campRoutes = require('../routes/camps');
const chatRoutes = require('../routes/chat');
const hospitalRoutes = require('../routes/hospitals');

const JWT_SECRET = process.env.JWT_SECRET || 'lifeshare_jwt_secret_key_2025';
const TAG = `__e2e_${Date.now()}__`;

// Build isolated Express instance mirroring server.js middleware & error handler
function buildApp() {
  const app = express();
  app.use(cors());
  app.use(express.json());
  app.use('/api/auth', authRoutes);
  app.use('/api/users', userRoutes);
  app.use('/api/emergencies', emergencyRoutes);
  app.use('/api/notifications', notificationRoutes);
  app.use('/api/admin', adminRoutes);
  app.use('/api/stats', statsRoutes);
  app.use('/api/camps', campRoutes);
  app.use('/api/chat', chatRoutes);
  app.use('/api/hospitals', hospitalRoutes);
  app.get('/api/health', (req, res) => res.json({ success: true, status: 'UP' }));
  app.use((req, res) => res.status(404).json({ success: false, message: 'Not found' }));
  app.use((err, req, res, next) => {
    if (err && err.name === 'CastError') {
      return res.status(400).json({ success: false, code: 'INVALID_ID', message: 'Invalid ID' });
    }
    if (err && err.name === 'ValidationError') {
      return res.status(400).json({ success: false, code: 'VALIDATION_ERROR', message: err.message });
    }
    if (err && (err.type === 'entity.parse.failed' || (err instanceof SyntaxError && err.status === 400))) {
      return res.status(400).json({ success: false, code: 'INVALID_JSON', message: 'Malformed JSON' });
    }
    return res.status(err.status || 500).json({ success: false, message: err.message || 'Server error' });
  });
  return app;
}

function request(baseUrl, method, urlPath, { token, body, rawBody } = {}) {
  return new Promise((resolve, reject) => {
    const url = new URL(urlPath, baseUrl);
    const payload = rawBody !== undefined ? rawBody : (body !== undefined ? JSON.stringify(body) : null);
    const headers = {};
    if (payload !== null) {
      headers['Content-Type'] = 'application/json';
      headers['Content-Length'] = Buffer.byteLength(payload);
    }
    if (token) headers['Authorization'] = `Bearer ${token}`;

    const req = http.request(url, { method, headers }, (res) => {
      let data = '';
      res.on('data', (chunk) => { data += chunk; });
      res.on('end', () => {
        let json = null;
        try { json = JSON.parse(data); } catch (_) {}
        resolve({ status: res.statusCode, body: json, raw: data });
      });
    });
    req.on('error', reject);
    if (payload !== null) req.write(payload);
    req.end();
  });
}

function signToken(user) {
  return jwt.sign(
    { id: String(user._id), email: user.email, role: user.role, name: user.name },
    JWT_SECRET,
    { expiresIn: '1h' }
  );
}

const results = [];
async function test(name, fn) {
  try {
    await fn();
    results.push({ name, ok: true });
    console.log(`✅ PASS: ${name}`);
  } catch (err) {
    results.push({ name, ok: false, error: err.message });
    console.error(`❌ FAIL: ${name} -> ${err.message}`);
  }
}

(async () => {
  await mongoose.connect(process.env.MONGO_URI);
  const app = buildApp();
  const server = app.listen(0, '127.0.0.1');
  await new Promise((res) => server.once('listening', res));
  const port = server.address().port;
  const baseUrl = `http://127.0.0.1:${port}`;

  const createdUserIds = [];
  const createdEmergencyIds = [];
  const createdCampIds = [];
  const createdDonationIds = [];
  const createdHospitalIds = [];

  const requesterEmail = `${TAG}_req@e2e.local`;
  const donorEmail = `${TAG}_donor@e2e.local`;
  const adminEmail = `${TAG}_admin@e2e.local`;
  const coordEmail = `${TAG}_coord@e2e.local`;
  const password = 'TestPassword@123';

  let reqUser, donorUser, adminUser, coordUser;
  let reqToken, donorToken, adminToken, coordToken;
  let emergency1Id, emergency2Id;

  try {
    const initialUserCount = await User.countDocuments();
    console.log(`ℹ️ Initial DB users: ${initialUserCount}`);

    // 1. Health & Stats
    await test('Health endpoint returns 200', async () => {
      const r = await request(baseUrl, 'GET', '/api/health');
      assert.strictEqual(r.status, 200);
      assert.strictEqual(r.body.status, 'UP');
    });

    await test('Stats summary returns valid counts', async () => {
      const r = await request(baseUrl, 'GET', '/api/stats/summary');
      assert.strictEqual(r.status, 200);
      assert.strictEqual(typeof r.body.stats.totalDonors, 'number');
    });

    // 2. Auth Edge Cases
    await test('Register requester donor succeeds', async () => {
      const r = await request(baseUrl, 'POST', '/api/auth/register', {
        body: { name: `${TAG} Requester`, email: requesterEmail, mobile: '9990001111', password, bloodGroup: 'O+', city: 'Bhubaneswar' }
      });
      assert.ok([200, 201].includes(r.status), `Expected 200/201, got ${r.status}: ${r.raw}`);
      reqUser = await User.findOne({ email: requesterEmail });
      assert.ok(reqUser);
      createdUserIds.push(reqUser._id);
      reqToken = signToken(reqUser);
    });

    await test('Duplicate email registration returns 409', async () => {
      const r = await request(baseUrl, 'POST', '/api/auth/register', {
        body: { name: 'Dup User', email: requesterEmail, mobile: '9990001112', password, bloodGroup: 'O+', city: 'Bhubaneswar' }
      });
      assert.ok([400, 409].includes(r.status), `Expected 400/409, got ${r.status}`);
    });

    await test('Wrong password login returns 401', async () => {
      const r = await request(baseUrl, 'POST', '/api/auth/login', {
        body: { email: requesterEmail, password: 'WrongPassword!' }
      });
      assert.strictEqual(r.status, 401);
    });

    await test('Malformed JSON returns 400 (not 500)', async () => {
      const r = await request(baseUrl, 'POST', '/api/auth/login', { rawBody: '{bad-json' });
      assert.strictEqual(r.status, 400);
      assert.strictEqual(r.body.code, 'INVALID_JSON');
    });

    await test('Protected profile endpoint rejects missing/bad JWT with 401', async () => {
      const r1 = await request(baseUrl, 'GET', '/api/users/me');
      assert.strictEqual(r1.status, 401);
      const r2 = await request(baseUrl, 'GET', '/api/users/me', { token: 'invalid.jwt.token' });
      assert.strictEqual(r2.status, 401);
    });

    // Seed temp donor, admin, coordinator directly for RBAC & lifecycle tests
    donorUser = await User.create({
      name: `${TAG} Donor`, email: donorEmail, mobile: '9990002222', password, bloodGroup: 'O+',
      city: 'Bhubaneswar', role: 'DONOR', isAvailable: true, accountStatus: 'ACTIVE'
    });
    adminUser = await User.create({
      name: `${TAG} Admin`, email: adminEmail, mobile: '9990003333', password, bloodGroup: 'O+',
      city: 'Bhubaneswar', role: 'ADMIN', isAvailable: false, accountStatus: 'ACTIVE'
    });
    coordUser = await User.create({
      name: `${TAG} Coord`, email: coordEmail, mobile: '9990004444', password, bloodGroup: 'O+',
      city: 'Bhubaneswar', role: 'COORDINATOR', isAvailable: false, accountStatus: 'ACTIVE'
    });
    createdUserIds.push(donorUser._id, adminUser._id, coordUser._id);
    donorToken = signToken(donorUser);
    adminToken = signToken(adminUser);
    coordToken = signToken(coordUser);

    // 3. RBAC checks
    await test('Non-admin calling /api/admin/stats is rejected with 403', async () => {
      const r = await request(baseUrl, 'GET', '/api/admin/stats', { token: donorToken });
      assert.strictEqual(r.status, 403);
    });

    await test('Admin calling /api/admin/stats succeeds', async () => {
      const r = await request(baseUrl, 'GET', '/api/admin/stats', { token: adminToken });
      assert.strictEqual(r.status, 200);
      assert.strictEqual(r.body.success, true);
    });

    // 4. Emergency CRUD & Validation Edge Cases
    await test('Invalid ObjectId on GET /api/emergencies/:id returns 400 (not 500)', async () => {
      const r = await request(baseUrl, 'GET', '/api/emergencies/not-a-valid-id');
      assert.strictEqual(r.status, 400);
    });

    await test('Non-existent ObjectId on GET /api/emergencies/:id returns 404 POST_UNAVAILABLE', async () => {
      const fakeId = new mongoose.Types.ObjectId().toString();
      const r = await request(baseUrl, 'GET', `/api/emergencies/${fakeId}`);
      assert.strictEqual(r.status, 404);
      assert.strictEqual(r.body.code, 'POST_UNAVAILABLE');
    });

    await test('Create emergency + appears in /list and /my-requests', async () => {
      const r = await request(baseUrl, 'POST', '/api/emergencies/create', {
        token: reqToken,
        body: {
          patientName: `${TAG} Patient 1`,
          bloodGroup: 'O+',
          unitsRequired: 1,
          hospital: 'Apollo Hospitals',
          city: 'Bhubaneswar',
          contactNumber: '9990001111',
          urgency: 'CRITICAL'
        }
      });
      assert.ok([200, 201].includes(r.status), `Got ${r.status}: ${r.raw}`);
      emergency1Id = r.body.emergency?._id || r.body.emergency?.id || r.body.request?._id;
      assert.ok(emergency1Id, `Missing emergency id: ${r.raw}`);
      createdEmergencyIds.push(new mongoose.Types.ObjectId(emergency1Id));

      const listRes = await request(baseUrl, 'GET', '/api/emergencies/list');
      assert.ok(listRes.body.requests.some(e => e._id === emergency1Id), 'Not found in /list');

      const myRes = await request(baseUrl, 'GET', '/api/emergencies/my-requests', { token: reqToken });
      assert.strictEqual(myRes.status, 200);
      assert.ok(myRes.body.requests.some(e => e._id === emergency1Id), 'Not found in /my-requests');

      const detRes = await request(baseUrl, 'GET', `/api/emergencies/${emergency1Id}`, { token: reqToken });
      assert.strictEqual(detRes.status, 200);
      assert.strictEqual(typeof detRes.body.emergency.city, 'string');
      assert.strictEqual(typeof detRes.body.emergency.requester, 'string');
    });

    // 5. Donor Journey State Machine
    await test('Donor journey: ACCEPTED -> TRAVELLING -> ARRIVED', async () => {
      const r1 = await request(baseUrl, 'POST', `/api/emergencies/${emergency1Id}/respond`, {
        token: donorToken, body: { action: 'ACCEPTED' }
      });
      assert.strictEqual(r1.status, 200, `Accept failed: ${r1.raw}`);

      const r2 = await request(baseUrl, 'POST', `/api/emergencies/${emergency1Id}/respond`, {
        token: donorToken, body: { action: 'TRAVELLING' }
      });
      assert.strictEqual(r2.status, 200, `Travelling failed: ${r2.raw}`);

      const r3 = await request(baseUrl, 'POST', `/api/emergencies/${emergency1Id}/respond`, {
        token: donorToken, body: { action: 'ARRIVED' }
      });
      assert.strictEqual(r3.status, 200, `Arrived failed: ${r3.raw}`);
    });

    await test('Non-owner cannot delete another user emergency (403)', async () => {
      const r = await request(baseUrl, 'DELETE', `/api/emergencies/${emergency1Id}`, { token: donorToken });
      assert.strictEqual(r.status, 403);
    });

    // 6. Account Deletion Cascade & Orphan Prevention (including ARRIVED donor!)
    await test('Requester self-delete soft-deletes, cancels ARRIVED donor, notifies donor, deletes DeviceToken', async () => {
      await DeviceToken.create({ userId: reqUser._id, token: `${TAG}_tok`, platform: 'ANDROID' });

      const delRes = await request(baseUrl, 'DELETE', '/api/users/account', { token: reqToken });
      assert.strictEqual(delRes.status, 200, `Delete failed: ${delRes.raw}`);

      // Requester still exists (soft-deleted & anonymized, NO broken refs)
      const reloadedReq = await User.findById(reqUser._id);
      assert.ok(reloadedReq, 'User doc was hard-deleted instead of soft-deleted!');
      assert.strictEqual(reloadedReq.isDeleted, true);
      assert.ok(reloadedReq.email.endsWith('@deleted.local'));

      // DeviceTokens purged
      const dtLeft = await DeviceToken.countDocuments({ userId: reqUser._id });
      assert.strictEqual(dtLeft, 0);

      // Emergency cancelled
      const reloadedEm = await EmergencyRequest.findById(emergency1Id);
      assert.strictEqual(reloadedEm.status, 'CANCELLED');

      // ARRIVED donor response cancelled & donor availability restored
      const reloadedResp = await EmergencyResponse.findOne({ requestId: emergency1Id, donorId: donorUser._id });
      assert.strictEqual(reloadedResp.status, 'CANCELLED');
      const reloadedDonor = await User.findById(donorUser._id);
      assert.strictEqual(reloadedDonor.isAvailable, true);

      // Donor received in-app cancellation notification
      const donorNotif = await Notification.findOne({ userId: donorUser._id, type: 'EMERGENCY_CANCELLED' });
      assert.ok(donorNotif, 'Donor did not receive EMERGENCY_CANCELLED notification');

      // Detail endpoint returns 410 POST_UNAVAILABLE
      const detAfter = await request(baseUrl, 'GET', `/api/emergencies/${emergency1Id}`);
      assert.strictEqual(detAfter.status, 410);
      assert.strictEqual(detAfter.body.code, 'POST_UNAVAILABLE');
    });

    // 7. Closed Emergency Guard
    await test('Responding to CANCELLED emergency returns 409 EMERGENCY_CLOSED', async () => {
      const r = await request(baseUrl, 'POST', `/api/emergencies/${emergency1Id}/respond`, {
        token: donorToken, body: { action: 'ACCEPTED' }
      });
      assert.strictEqual(r.status, 409);
      assert.strictEqual(r.body.code, 'EMERGENCY_CLOSED');
    });

    // 8. Admin Ban/Suspend Cascade on Responding Donor
    await test('Admin suspend on responding donor cancels response & resets emergency acceptedCount', async () => {
      const em2 = await EmergencyRequest.create({
        requester: coordUser._id,
        postedBy: coordUser.email,
        patientName: `${TAG} Patient 2`,
        bloodGroup: 'O+',
        unitsRequired: 1,
        hospital: 'AIIMS Bhubaneswar',
        contactNumber: '9990004444',
        urgency: 'URGENT',
        status: 'SEARCHING'
      });
      emergency2Id = String(em2._id);
      createdEmergencyIds.push(em2._id);

      const acc = await request(baseUrl, 'POST', `/api/emergencies/${emergency2Id}/respond`, {
        token: donorToken, body: { action: 'ACCEPTED' }
      });
      assert.strictEqual(acc.status, 200);

      await handleUserLifecycleChange(donorUser._id, 'SUSPENDED', 'E2E admin ban test', adminUser);

      const respAfter = await EmergencyResponse.findOne({ requestId: em2._id, donorId: donorUser._id });
      assert.strictEqual(respAfter.status, 'CANCELLED');

      const emAfter = await EmergencyRequest.findById(em2._id);
      assert.strictEqual(emAfter.acceptedCount, 0);
      assert.strictEqual(emAfter.status, 'SEARCHING');
    });

    // 9. Notifications CRUD
    await test('Notifications list -> mark read -> clear-all works', async () => {
      const listRes = await request(baseUrl, 'GET', '/api/notifications', { token: donorToken });
      assert.strictEqual(listRes.status, 200);
      assert.ok(Array.isArray(listRes.body.notifications));
      const clearRes = await request(baseUrl, 'DELETE', '/api/notifications/clear-all', { token: donorToken });
      assert.strictEqual(clearRes.status, 200);
    });

    // 10. Camp RSVP Toggle & List
    await test('Camp list & RSVP toggle on/off works', async () => {
      const camp = await BloodCamp.create({
        title: `${TAG} Drive`,
        organizerName: 'LifeShare E2E',
        venueAddress: 'Test Auditorium',
        cityName: 'Bhubaneswar',
        startDate: new Date(Date.now() + 86400000),
        endDate: new Date(Date.now() + 86400000 + 8 * 3600000),
        startTime: '09:00',
        endTime: '17:00',
        latitude: 20.2961,
        longitude: 85.8245,
        rsvpUsers: []
      });
      createdCampIds.push(camp._id);

      const listRes = await request(baseUrl, 'GET', '/api/camps');
      assert.strictEqual(listRes.status, 200);
      assert.ok(Array.isArray(listRes.body.camps || listRes.body.data));

      const rsvpOn = await request(baseUrl, 'POST', `/api/camps/${camp._id}/rsvp`, { token: coordToken });
      assert.strictEqual(rsvpOn.status, 200, `RSVP on failed: ${rsvpOn.raw}`);
      const rsvpOff = await request(baseUrl, 'POST', `/api/camps/${camp._id}/rsvp`, { token: coordToken });
      assert.strictEqual(rsvpOff.status, 200, `RSVP off failed: ${rsvpOff.raw}`);
    });

    // 11. Chat Message History (POST & GET) + Non-Participant Guard
    await test('Emergency chat POST & GET messages works', async () => {
      const emChat = await EmergencyRequest.create({
        requester: coordUser._id,
        postedBy: coordUser.email,
        patientName: `${TAG} Chat Patient`,
        bloodGroup: 'O+',
        unitsRequired: 1,
        hospital: 'AIIMS Bhubaneswar',
        contactNumber: '9990004444',
        urgency: 'URGENT',
        status: 'SEARCHING'
      });
      createdEmergencyIds.push(emChat._id);

      const postMsg = await request(baseUrl, 'POST', `/api/chat/${emChat._id}/messages`, {
        token: coordToken,
        body: { messageText: 'E2E test coordination message', messageType: 'TEXT' }
      });
      assert.ok([200, 201].includes(postMsg.status), `Chat POST failed: ${postMsg.raw}`);

      const getMsgs = await request(baseUrl, 'GET', `/api/chat/${emChat._id}/messages`, {
        token: coordToken
      });
      assert.strictEqual(getMsgs.status, 200, `Chat GET failed: ${getMsgs.raw}`);
      assert.ok((getMsgs.body.messages || []).length >= 1, 'Expected at least 1 chat message');
    });

    // 12. Coordinator / Admin 2FA QR Verification (wrong PIN -> 400, valid -> 200 + DonationHistory)
    await test('Verify-donation rejects wrong handshake PIN (400) and succeeds with valid PIN (200)', async () => {
      // Reactivate temp donor for verification flow
      await User.findByIdAndUpdate(donorUser._id, { accountStatus: 'ACTIVE', isDeleted: false, isAvailable: true });

      const emVerify = await EmergencyRequest.create({
        requester: coordUser._id,
        postedBy: coordUser.email,
        patientName: `${TAG} Verify Patient`,
        bloodGroup: 'O+',
        unitsRequired: 1,
        hospital: 'AIIMS Bhubaneswar',
        contactNumber: '9990004444',
        urgency: 'URGENT',
        status: 'SEARCHING'
      });
      createdEmergencyIds.push(emVerify._id);

      await request(baseUrl, 'POST', `/api/emergencies/${emVerify._id}/respond`, {
        token: donorToken, body: { action: 'ACCEPTED' }
      });
      await request(baseUrl, 'POST', `/api/emergencies/${emVerify._id}/respond`, {
        token: donorToken, body: { action: 'TRAVELLING' }
      });
      await request(baseUrl, 'POST', `/api/emergencies/${emVerify._id}/respond`, {
        token: donorToken, body: { action: 'ARRIVED' }
      });

      const respDoc = await EmergencyResponse.findOne({ requestId: emVerify._id, donorId: donorUser._id });
      assert.ok(respDoc, 'Expected donor response record');
      const pin = respDoc.handshakeCode || '1234';
      if (!respDoc.handshakeCode) {
        respDoc.handshakeCode = pin;
        await respDoc.save();
      }

      // Donor cannot self-verify (403)
      const selfVerify = await request(baseUrl, 'POST', `/api/emergencies/${emVerify._id}/verify-donation`, {
        token: donorToken, body: { donorId: String(donorUser._id), handshakeCode: pin }
      });
      assert.strictEqual(selfVerify.status, 403, `Self-verify should be 403, got ${selfVerify.status}`);

      // Wrong handshake PIN rejected (400)
      const badPin = await request(baseUrl, 'POST', `/api/emergencies/${emVerify._id}/verify-donation`, {
        token: adminToken, body: { donorId: String(donorUser._id), handshakeCode: '0000' === pin ? '9999' : '0000' }
      });
      assert.strictEqual(badPin.status, 400, `Wrong PIN should be 400, got ${badPin.status}: ${badPin.raw}`);

      // Valid Admin verification succeeds & creates DonationHistory
      const okVerify = await request(baseUrl, 'POST', `/api/emergencies/${emVerify._id}/verify-donation`, {
        token: adminToken, body: { donorId: String(donorUser._id), handshakeCode: pin }
      });
      assert.strictEqual(okVerify.status, 200, `Valid verify failed: ${okVerify.raw}`);
      if (okVerify.body.donation?._id) {
        createdDonationIds.push(new mongoose.Types.ObjectId(okVerify.body.donation._id));
      }
      assert.ok(okVerify.body.certificateId, 'Expected certificateId');
      const verifiedDonor = await User.findById(donorUser._id);
      assert.strictEqual(verifiedDonor.verificationStatus, 'DONOR_VERIFIED', 'Donor should be auto-verified after donation');
    });

    // 13. Safe Hospital Edit, Impact Check, Archive, Restore & Delete Guards
    await test('Hospital impact, edit + syncActiveEmergencies, 409 delete block, archive/restore & public filter', async () => {
      const hosp = await Hospital.create({
        name: `${TAG} Hospital`,
        address: '123 Test Rd, Bhubaneswar',
        phone: '9990005555',
        location: { type: 'Point', coordinates: [85.8245, 20.2961] },
        verified: true,
        isVerified: true,
        isActive: true
      });
      createdHospitalIds.push(hosp._id);

      // RBAC: non-admin rejected from /impact
      const nonAdminImp = await request(baseUrl, 'GET', `/api/admin/hospitals/${hosp._id}/impact`, { token: donorToken });
      assert.strictEqual(nonAdminImp.status, 403);

      // Empty hospital can be hard-deleted
      const impEmpty = await request(baseUrl, 'GET', `/api/admin/hospitals/${hosp._id}/impact`, { token: adminToken });
      assert.strictEqual(impEmpty.status, 200);
      assert.strictEqual(impEmpty.body.impact.canHardDelete, true);

      // Invalid hospital ID returns 400 (never 500)
      const badHosp = await request(baseUrl, 'GET', '/api/admin/hospitals/bad-id/impact', { token: adminToken });
      assert.strictEqual(badHosp.status, 400);

      // Link an active emergency to this hospital
      const emHosp = await EmergencyRequest.create({
        requester: coordUser._id,
        postedBy: coordUser.email,
        patientName: `${TAG} Hospital Patient`,
        bloodGroup: 'O+',
        unitsRequired: 1,
        hospitalId: hosp._id,
        hospital: hosp.name,
        hospitalAddress: hosp.address,
        contactNumber: '9990004444',
        urgency: 'URGENT',
        status: 'SEARCHING'
      });
      createdEmergencyIds.push(emHosp._id);

      // Impact check blocks hard delete
      const impActive = await request(baseUrl, 'GET', `/api/admin/hospitals/${hosp._id}/impact`, { token: adminToken });
      assert.strictEqual(impActive.body.impact.activeEmergencies, 1);
      assert.strictEqual(impActive.body.impact.canHardDelete, false);

      const hardDelBlocked = await request(baseUrl, 'DELETE', `/api/admin/hospitals/${hosp._id}`, { token: adminToken });
      assert.strictEqual(hardDelBlocked.status, 409, `Expected 409 HOSPITAL_IN_USE, got ${hardDelBlocked.status}`);
      assert.strictEqual(hardDelBlocked.body.code, 'HOSPITAL_IN_USE');

      // Archive succeeds & hides from public GET /api/hospitals
      const archRes = await request(baseUrl, 'DELETE', `/api/admin/hospitals/${hosp._id}?archive=true`, { token: adminToken });
      assert.strictEqual(archRes.status, 200);
      const pubAfterArch = await request(baseUrl, 'GET', '/api/hospitals');
      assert.strictEqual(pubAfterArch.status, 200);
      assert.ok(!pubAfterArch.body.hospitals.some(h => String(h._id || h.id) === String(hosp._id)), 'Archived hospital should be hidden');

      // Edit with syncActiveEmergencies=true + restore isActive=true
      const newName = `${TAG} Hospital Updated`;
      const patchRes = await request(baseUrl, 'PATCH', `/api/admin/hospitals/${hosp._id}`, {
        token: adminToken,
        body: { name: newName, address: '456 New Rd', phone: '9990006666', isActive: true, syncActiveEmergencies: true }
      });
      assert.strictEqual(patchRes.status, 200);
      const syncedEm = await EmergencyRequest.findById(emHosp._id);
      assert.strictEqual(syncedEm.hospital, newName);

      // Restored hospital reappears in public GET /api/hospitals
      const pubAfterRestore = await request(baseUrl, 'GET', '/api/hospitals');
      assert.ok(pubAfterRestore.body.hospitals.some(h => String(h._id || h.id) === String(hosp._id)), 'Restored hospital should be visible');

      // Mark emergency completed -> hard delete still blocked by HOSPITAL_HAS_HISTORY
      await EmergencyRequest.findByIdAndUpdate(emHosp._id, { status: 'COMPLETED', isFulfilled: true });
      const histBlock = await request(baseUrl, 'DELETE', `/api/admin/hospitals/${hosp._id}`, { token: adminToken });
      assert.strictEqual(histBlock.status, 409, `Expected 409 HOSPITAL_HAS_HISTORY, got ${histBlock.status}`);
      assert.strictEqual(histBlock.body.code, 'HOSPITAL_HAS_HISTORY');
    });

    // 14. Orphaned Emergency & Invalid ID Exception Resilience
    await test('Orphaned emergency (requester: null) is excluded from /list and returns 410 on /:id', async () => {
      const orphanEm = await EmergencyRequest.create({
        requester: null,
        postedBy: '',
        patientName: `${TAG} Orphan`,
        bloodGroup: 'A+',
        unitsRequired: 1,
        hospital: 'Capital Hospital',
        contactNumber: '9990007777',
        urgency: 'URGENT',
        status: 'SEARCHING'
      });
      createdEmergencyIds.push(orphanEm._id);

      const listRes = await request(baseUrl, 'GET', '/api/emergencies/list');
      assert.ok(!listRes.body.requests.some(e => e._id === String(orphanEm._id)), 'Orphaned emergency leaked into /list');

      const detRes = await request(baseUrl, 'GET', `/api/emergencies/${orphanEm._id}`);
      assert.strictEqual(detRes.status, 410);
      assert.strictEqual(detRes.body.code, 'POST_UNAVAILABLE');
    });

    await test('Invalid ObjectIds across endpoints return 400 (zero 500 crashes)', async () => {
      const r1 = await request(baseUrl, 'GET', '/api/emergencies/invalid-id/tracking', { token: donorToken });
      assert.strictEqual(r1.status, 400);
      const r2 = await request(baseUrl, 'DELETE', '/api/notifications/invalid-id', { token: donorToken });
      assert.strictEqual(r2.status, 400);
      const r3 = await request(baseUrl, 'POST', '/api/emergencies/invalid-id/respond', { token: donorToken, body: { action: 'ACCEPTED' } });
      assert.strictEqual(r3.status, 400);
    });

    // 15. Resolve/Fulfill Emergency Releases & Notifies En-Route Donor
    await test('POST /resolve fulfills emergency, releases TRAVELLING donor, restores availability, and notifies donor', async () => {
      await User.findByIdAndUpdate(donorUser._id, { accountStatus: 'ACTIVE', isDeleted: false, isAvailable: true, lastDonationDate: null });
      const emRes = await EmergencyRequest.create({
        requester: coordUser._id,
        postedBy: coordUser.email,
        patientName: `${TAG} Resolve Patient`,
        bloodGroup: 'O+',
        unitsRequired: 1,
        hospital: 'AIIMS Bhubaneswar',
        contactNumber: '9990004444',
        urgency: 'CRITICAL',
        status: 'SEARCHING'
      });
      createdEmergencyIds.push(emRes._id);

      await request(baseUrl, 'POST', `/api/emergencies/${emRes._id}/respond`, {
        token: donorToken, body: { action: 'ACCEPTED' }
      });
      await request(baseUrl, 'POST', `/api/emergencies/${emRes._id}/respond`, {
        token: donorToken, body: { action: 'TRAVELLING' }
      });

      const resolveOut = await request(baseUrl, 'POST', `/api/emergencies/${emRes._id}/resolve`, {
        token: adminToken, body: { reason: 'E2E fulfilled test' }
      });
      assert.strictEqual(resolveOut.status, 200, `Resolve failed: ${resolveOut.raw}`);
      assert.strictEqual(resolveOut.body.notifiedDonors, 1);

      const reloadedEm = await EmergencyRequest.findById(emRes._id);
      assert.strictEqual(reloadedEm.status, 'FULFILLED');
      assert.strictEqual(reloadedEm.isFulfilled, true);

      const reloadedDonor = await User.findById(donorUser._id);
      assert.strictEqual(reloadedDonor.isAvailable, true);

      const notif = await Notification.findOne({ userId: donorUser._id, type: 'EMERGENCY_RESOLVED' });
      assert.ok(notif, 'Expected EMERGENCY_RESOLVED notification for en-route donor');

      const chatMsg = await ChatMessage.findOne({ emergencyRequestId: emRes._id, messageType: 'STATUS_CHANGE' });
      assert.ok(chatMsg, 'Expected STATUS_CHANGE message in chat room');
    });

  } finally {
    // STRICT CLEANUP — leave zero __e2e_ test artifacts behind
    if (createdDonationIds.length > 0) {
      await DonationHistory.deleteMany({ _id: { $in: createdDonationIds } });
    }
    if (createdHospitalIds.length > 0) {
      await Hospital.deleteMany({ _id: { $in: createdHospitalIds } });
    }
    if (createdCampIds.length > 0) {
      await BloodCamp.deleteMany({ _id: { $in: createdCampIds } });
    }
    if (createdEmergencyIds.length > 0) {
      await DonationHistory.deleteMany({ $or: [{ requestId: { $in: createdEmergencyIds } }, { emergencyRequestId: { $in: createdEmergencyIds } }] });
      await EmergencyResponse.deleteMany({ $or: [{ requestId: { $in: createdEmergencyIds } }, { emergencyRequestId: { $in: createdEmergencyIds } }] });
      await ChatMessage.deleteMany({ emergencyRequestId: { $in: createdEmergencyIds } });
      await EmergencyRequest.deleteMany({ _id: { $in: createdEmergencyIds } });
    }
    if (createdUserIds.length > 0) {
      await Notification.deleteMany({ userId: { $in: createdUserIds } });
      await DeviceToken.deleteMany({ userId: { $in: createdUserIds } });
      await User.deleteMany({ _id: { $in: createdUserIds } });
    }
    server.close();
    const finalUserCount = await User.countDocuments();
    console.log(`ℹ️ Final DB users after cleanup: ${finalUserCount}`);
    await mongoose.disconnect();
  }

  const passed = results.filter(r => r.ok).length;
  const failed = results.filter(r => !r.ok).length;
  console.log(`\n=== SUMMARY: ${passed} passed, ${failed} failed (total ${results.length}) ===`);
  if (failed > 0) process.exit(1);
})();
