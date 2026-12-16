# Material Inventory — sample requests and responses

Base URL:

```
http://localhost:7001/Inventory/RSOpenAPI/resourceInventoryManagement/v4/material-stock
```

`quantity` on a material is the available stock. Reserve decreases it. Unreserve adds the released
number back. Confirm moves reserved quantity to consumed. Release moves consumed quantity back to
reserved and leaves available stock unchanged.

## GET /materials?materialName=screw&city=chicago

Returns materials whose name contains `screw` and whose available quantity is greater than zero.
`materialId` works the same way. `city` keeps materials whose `stockLocation` (a `uim_place.id`) is
a place whose city contains the value. All filters can be combined. Omit them all to list every
available material.

```json
[
  {
    "materialId": "RM-001",
    "materialName": "Roofing Screw with EPDM Washer",
    "packSize": "100 pcs/box",
    "quantity": 72,
    "manufacturer": "Hilti",
    "specifications": "SS 304, 65 mm length, hex head",
    "stockLocation": "PLACE-WH-CENTRAL"
  },
  {
    "materialId": "RM-011",
    "materialName": "Roofing Screw with EPDM Washer",
    "packSize": "50 pcs/box",
    "quantity": 41,
    "manufacturer": "Hilti",
    "specifications": "SS 304, 65 mm length, hex head",
    "stockLocation": "PLACE-RS-EAST"
  }
]
```

## POST /reservations

Send `reservationId` to store that id. Omit it and the response carries a generated `RSV-` id.
Every line is reserved together, or none are.

```json
{
  "reservationId": "RSV-1001",
  "materials": [
    { "materialId": "RM-001", "quantity": 10 },
    { "materialId": "RM-002", "quantity": 4 }
  ]
}
```

HTTP 201:

```json
{
  "reservationId": "RSV-1001",
  "status": "RESERVED",
  "materials": [
    {
      "materialId": "RM-001",
      "materialName": "Roofing Screw with EPDM Washer",
      "packSize": "100 pcs/box",
      "manufacturer": "Hilti",
      "specifications": "SS 304, 65 mm length, hex head",
      "reservedQuantity": 10,
      "consumedQuantity": 0,
      "availableQuantity": 62
    },
    {
      "materialId": "RM-002",
      "materialName": "PU Roofing Sealant",
      "packSize": "600 ml/cartridge",
      "manufacturer": "Sika",
      "specifications": "Polyurethane, weather-resistant",
      "reservedQuantity": 4,
      "consumedQuantity": 0,
      "availableQuantity": 52
    }
  ]
}
```

A quantity above available stock is HTTP 409 `INSUFFICIENT_QUANTITY`.

## POST /reservations/RSV-1001/unreserve

```json
{ "materials": [ { "materialId": "RM-001", "quantity": 3 } ] }
```

`RM-001` available quantity becomes 65. Reserved quantity on the line becomes 7.

## GET /reservations/RSV-1001

Returns the reservation in the same shape as the `POST /reservations` response. An unknown id is HTTP 404 `RESERVATION_NOT_FOUND`.

## PATCH /reservations/RSV-1001 (updateReservation)

Sets the target reserved quantity for each listed material. Materials not listed are left unchanged.

```json
{
  "materials": [
    { "materialId": "RM-001", "quantity": 5 },
    { "materialId": "RM-002", "quantity": 0 },
    { "materialId": "RM-003", "quantity": 2 }
  ]
}
```

- `RM-001` goes from 7 to 5 reserved, so 2 return to stock. Raising a target takes the difference from stock.
- `RM-002` with target `0` unreserves the material fully. The line is removed unless it has consumed quantity.
- `RM-003` is added as a new line.

Consumed (confirmed) quantities are never changed. A target increase above available stock is HTTP 409 `INSUFFICIENT_QUANTITY`.

## POST /reservations/RSV-1001/confirm

```json
{ "materials": [ { "materialId": "RM-001", "quantity": 7 } ] }
```

Those 7 move from reserved to consumed. Available quantity stays 65.

## POST /reservations/RSV-1001/release

```json
{ "materials": [ { "materialId": "RM-001", "quantity": 7 } ] }
```

Those 7 move from consumed back to reserved. Available quantity stays 65.
