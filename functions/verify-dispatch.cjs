// Run with firebase emulators:exec --only firestore --project demo-taxigo.
const assert = require("node:assert/strict");
const host = process.env.FIRESTORE_EMULATOR_HOST;
assert(host && /^(localhost|127\.0\.0\.1):\d+$/.test(host));
const project = "demo-taxigo";
const root = "projects/" + project + "/databases/(default)/documents";
const url = "http://" + host + "/v1/" + root;
function token(uid) {
  if (uid === "owner") return uid;
  const now = Math.floor(Date.now()/1000);
  const encode = obj => Buffer.from(JSON.stringify(obj)).toString("base64url");
  return encode({alg:"none",typ:"JWT"})+"."+encode({sub:uid,user_id:uid,aud:project,iss:"https://securetoken.google.com/"+project,iat:now,exp:now+3600,firebase:{sign_in_provider:"password"}})+".";
}
function write(path, data, partial = false, stamp) {
  const fields = {};
  for (const [k,v] of Object.entries(data)) fields[k] = v === null ? {nullValue:null} :
    typeof v === "object" ? {mapValue:{fields:{
      latitude:{doubleValue:v.latitude}, longitude:{doubleValue:v.longitude}, addressName:{stringValue:v.addressName}
    }}} :
    typeof v === "boolean" ? {booleanValue:v} : typeof v === "number" ? {integerValue:String(v)} : {stringValue:v};
  const w = {update:{name:root+"/"+path,fields}};
  if (partial) w.updateMask = {fieldPaths:Object.keys(data)};
  if (stamp) w.updateTransforms = [{fieldPath:stamp,setToServerValue:"REQUEST_TIME"}];
  return w;
}
async function commit(uid,writes,allowed=true) {
  const r = await fetch(url+":commit",{method:"POST",headers:{Authorization:"Bearer "+token(uid),"Content-Type":"application/json"},body:JSON.stringify({writes})});
  assert.equal(r.status,allowed?200:403,uid+" "+await r.text());
}
async function checkRead(uid, path, expected) {
  const response = await fetch(url + "/" + path, {headers: {Authorization: "Bearer " + token(uid)}});
  assert.equal(response.status, expected, uid + " reading " + path);
}
async function main() {
  const passengerId="p", id="trip", trip="rides/"+id;
  await commit("owner",[write("users/p",{role:"PASAJERO"}),...["a","b"].flatMap(d=>[write("users/"+d,{role:"CONDUCTOR"}),write("drivers/"+d,{isOnline:true,isApproved:true,isSuspended:false})])]);
  const pickup = {latitude:6.244203, longitude:-75.581212, addressName:"Recogida manual Medellín"};
  const destination = {latitude:6.245, longitude:-75.574, addressName:"Calle 50, Parque Berrío, La Candelaria"};
  const endpoints = {pickupLocation:pickup,destinationLocation:destination};
  const offer=write("rideOffers/trip",{id,passengerId,...endpoints,estimatedFare:9500});
  await commit("p",[write("passengerTrips/p",{rideId:id}),write(trip,{id,passengerId,...endpoints,status:"SEARCHING",driverId:null,isRated:false,fixedFare:true,estimatedFare:9500}),offer]);
  await commit("p",[write(trip,{estimatedFare:1},true)],false);
  const preview = await fetch(url + "/rideOffers/trip", {headers:{Authorization:"Bearer "+token("a")}});
  assert.equal(preview.status,200);
  const previewFields=(await preview.json()).fields;
  for (const [field,point] of Object.entries(endpoints)) {
    assert.deepEqual(previewFields[field].mapValue.fields,{
      latitude:{doubleValue:point.latitude}, longitude:{doubleValue:point.longitude}, addressName:{stringValue:point.addressName}
    });
  }
  await checkRead("a",trip,403);
  console.log("Verified offer map endpoints and address before acceptance.");
  function assign(d) {
    return [write("drivers/"+d,{activeRideId:id},true),write("rideAssignments/"+d,{rideId:id,driverId:d,passengerId,status:"ACTIVE"},false,"acceptedAt"),write(trip,{driverId:d,status:"DRIVER_ASSIGNED",assignmentId:d},true),{delete:root+"/rideOffers/trip"}];
  }
  const contenders = ["a", "b"];
  const responses = await Promise.all(contenders.map(uid => fetch(url + ":commit", {
    method: "POST", headers: {Authorization: "Bearer " + token(uid), "Content-Type": "application/json"},
    body: JSON.stringify({writes: assign(uid)})
  })));
  assert.deepEqual(responses.map(r => r.status).sort(), [200, 403]);
  // Normalize the fixture names for the remaining steps, regardless of who won.
  const first = contenders[responses.findIndex(r => r.status === 200)];
  const second = contenders.find(uid => uid !== first);
  console.log("Concurrent acceptance: one commit accepted, one denied.");

  await checkRead("p", "drivers/" + first, 200);
  await checkRead(first, "drivers/" + first, 200);
  await checkRead(second, "drivers/" + first, 403);
  await commit(second,assign(second),false);
  await commit(first,[write(trip,{status:"SEARCHING",driverId:null,assignmentId:null,driverName:null,driverPhone:null,driverLocation:null,vehiclePlate:null,vehicleModel:null},true),write("drivers/" + first,{activeRideId:null},true),write("rideAssignments/" + first,{status:"RELEASED"},true,"closedAt"),offer]);
  await checkRead("p", "drivers/" + first, 403);
  await commit(second,assign(second));
  await checkRead("p", "drivers/" + second, 200);
  await commit("owner",[write("users/q",{role:"PASAJERO"})]);
  await commit("q",[write("passengerTrips/q",{rideId:"other"}),write("rides/other",{id:"other",passengerId:"q",status:"SEARCHING",driverId:null,isRated:false,fixedFare:true,estimatedFare:6500}),write("rideOffers/other",{id:"other",passengerId:"q",estimatedFare:6500})]);
  await commit(second,[write("drivers/" + second,{activeRideId:"other"},true),write("rideAssignments/duplicate",{rideId:"other",driverId:second,passengerId:"q",status:"ACTIVE"},false,"acceptedAt"),write("rides/other",{driverId:second,status:"DRIVER_ASSIGNED",assignmentId:"duplicate"},true)],false);
  await commit("q",[write("rides/other",{status:"CANCELLED",cancellationReason:"Cancelado por pasajero"},true),write("passengerTrips/q",{rideId:null},true),{delete:root+"/rideOffers/other"}]);
  for(const status of ["DRIVER_EN_ROUTE","ARRIVED","IN_PROGRESS"]) await commit(second,[write(trip,{status},true)]);
  await commit(second,[write(trip,{status:"COMPLETED",completedAtMillis:Date.now()},true),write("rideAssignments/" + second,{status:"COMPLETED"},true,"closedAt"),write("drivers/" + second,{activeRideId:null},true),write("passengerTrips/p",{rideId:null},true)]);
  await checkRead("p", "drivers/" + second, 403);
  console.log("Verified private driver reads for owner, unrelated account, assignment, release and completion.");
  for(const uid of ["p",second]) {
    const r=await fetch(url+"/"+trip,{headers:{Authorization:"Bearer "+token(uid)}});
    assert.equal(r.status,200);
    const fields = (await r.json()).fields;
    assert.equal(fields.estimatedFare.integerValue,"9500");
    assert.deepEqual(fields.pickupLocation.mapValue.fields, {
      latitude:{doubleValue:pickup.latitude}, longitude:{doubleValue:pickup.longitude},
      addressName:{stringValue:pickup.addressName}
    });
  }
  const next = "cancel-assigned";
  const assignment = "rideAssignments/last";
  await commit("p", [write("passengerTrips/p", {rideId:next}, true),
    write("rides/" + next, {id:next, passengerId, ...endpoints, status:"SEARCHING", driverId:null, isRated:false, fixedFare:true, estimatedFare:9500}),
    write("rideOffers/" + next, {id:next, passengerId, ...endpoints, estimatedFare:9500})]);
  await commit(first, [write("drivers/" + first, {activeRideId:next}, true),
    write(assignment, {rideId:next, driverId:first, passengerId, status:"ACTIVE"}, false, "acceptedAt"),
    write("rides/" + next, {driverId:first, status:"DRIVER_ASSIGNED", assignmentId:"last"}, true),
    {delete:root + "/rideOffers/" + next}]);
  await commit(first, [write("rides/" + next, {status:"DRIVER_EN_ROUTE"}, true)]);
  await commit("p", [write("rides/" + next, {status:"CANCELLED", cancellationReason:"Cancelado por el pasajero"}, true),
    write(assignment, {status:"CANCELLED"}, true, "closedAt"), write("drivers/" + first, {activeRideId:null}, true),
    write("passengerTrips/p", {rideId:null}, true)]);
  for (const uid of ["p", first]) {
    const response = await fetch(url + "/rides/" + next, {headers:{Authorization:"Bearer " + token(uid)}});
    assert.equal(response.status, 200);
    assert.equal((await response.json()).fields.status.stringValue, "CANCELLED");
  }
  console.log("Verified passenger cancellation while searching and after assignment, including both histories.");
  console.log("Verified fixed fare, reassignment, completion and shared receipt.");
}
main().catch(e=>{console.error(e);process.exitCode=1;});
