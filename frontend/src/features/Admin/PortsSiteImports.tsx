import { type FormEvent, useState } from 'react'
import styled from 'styled-components'

import {
  getErrorMessage,
  useImportAuctionMonthlySalesMutation,
  useImportAuctionSalesMutation,
  useImportHomePortsFromPortReturnsMutation,
  useImportHomePortsMutation,
  useImportPortPositionsMutation,
  useImportVesselOwnersMutation
} from '../../api/api'
import { Card, ErrorMessage, SecondaryButton, SuccessMessage } from '../../components/ui'
import { useTranslation } from '../../i18n'
import { COLORS } from '../../theme'

/** The home ports of the vessels, from a CSV file: replaces all the imported home ports */
export function HomePortsImport() {
  const { t } = useTranslation()
  const [importHomePorts, homePorts] = useImportHomePortsMutation()

  return (
    <Section>
      <FileForm
        id="home-ports-file"
        isLoading={homePorts.isLoading}
        label={t.admin.csvFile}
        onSubmit={importHomePorts}
      />
      {homePorts.error && <ErrorMessage>{getErrorMessage(homePorts.error, t)}</ErrorMessage>}
      {homePorts.data && (
        <SuccessMessage>
          {t.admin.homePortsResult(homePorts.data)}
          <Errors messages={homePorts.data.errors} />
        </SuccessMessage>
      )}
    </Section>
  )
}

/** The port each vessel returned to most, from a CSV file of returns to port: kept over the other sources */
export function HomePortsFromPortReturnsImport() {
  const { t } = useTranslation()
  const [importPortReturns, portReturns] = useImportHomePortsFromPortReturnsMutation()

  return (
    <Section>
      <FileForm
        id="port-returns-file"
        isLoading={portReturns.isLoading}
        label={t.admin.csvFile}
        onSubmit={importPortReturns}
      />
      {portReturns.error && <ErrorMessage>{getErrorMessage(portReturns.error, t)}</ErrorMessage>}
      {portReturns.data && (
        <SuccessMessage>
          {t.admin.portReturnsResult(portReturns.data)}
          {portReturns.data.ties.length > 0 && (
            <p>
              {t.admin.portReturnsTies} {portReturns.data.ties.join(', ')}
            </p>
          )}
          <Errors messages={portReturns.data.errors} />
        </SuccessMessage>
      )}
    </Section>
  )
}

/** The positions of the ports on the map, from a CSV file */
export function PortPositionsImport() {
  const { t } = useTranslation()
  const [importPortPositions, positions] = useImportPortPositionsMutation()

  return (
    <Section>
      <FileForm
        id="port-positions-file"
        isLoading={positions.isLoading}
        label={t.admin.csvFile}
        onSubmit={importPortPositions}
      />
      {positions.error && <ErrorMessage>{getErrorMessage(positions.error, t)}</ErrorMessage>}
      {positions.data && (
        <SuccessMessage>
          {t.admin.portPositionsResult(positions.data)}
          <Errors messages={positions.data.errors} />
        </SuccessMessage>
      )}
    </Section>
  )
}

/** The owners (armements) of the vessels, from a CSV file: replaces all the owners */
export function VesselOwnersImport() {
  const { t } = useTranslation()
  const [importVesselOwners, owners] = useImportVesselOwnersMutation()

  return (
    <Section>
      <FileForm
        id="vessel-owners-file"
        isLoading={owners.isLoading}
        label={t.admin.csvFile}
        onSubmit={importVesselOwners}
      />
      {owners.error && <ErrorMessage>{getErrorMessage(owners.error, t)}</ErrorMessage>}
      {owners.data && (
        <SuccessMessage>
          {t.admin.vesselOwnersResult(owners.data)}
          <Errors messages={owners.data.errors} />
        </SuccessMessage>
      )}
    </Section>
  )
}

/** The sales of the fish auctions, from FranceAgriMer's yearly workbook: replaces all the sales */
export function AuctionSalesImport() {
  const { t } = useTranslation()
  const [importAuctionSales, auctionSales] = useImportAuctionSalesMutation()

  return (
    <Section>
      <FileForm
        accept=".xlsm,.xlsx"
        id="auction-sales-file"
        isLoading={auctionSales.isLoading}
        label={t.admin.auctionSalesFile}
        onSubmit={importAuctionSales}
      />
      {auctionSales.error && <ErrorMessage>{getErrorMessage(auctionSales.error, t)}</ErrorMessage>}
      {auctionSales.data && <SuccessMessage>{t.admin.auctionSalesResult(auctionSales.data)}</SuccessMessage>}
    </Section>
  )
}

/** The seasons of the fish auctions, from FranceAgriMer's VISIONet monthly series: replaces all the monthly sales */
export function AuctionMonthlySalesImport() {
  const { t } = useTranslation()
  const [importAuctionMonthlySales, monthlySales] = useImportAuctionMonthlySalesMutation()

  return (
    <Section>
      <FileForm
        id="auction-monthly-sales-file"
        isLoading={monthlySales.isLoading}
        label={t.admin.auctionMonthlySalesFile}
        onSubmit={importAuctionMonthlySales}
      />
      {monthlySales.error && <ErrorMessage>{getErrorMessage(monthlySales.error, t)}</ErrorMessage>}
      {monthlySales.data && <SuccessMessage>{t.admin.auctionMonthlySalesResult(monthlySales.data)}</SuccessMessage>}
    </Section>
  )
}

type FileFormProps = {
  /** CSV by default */
  accept?: string
  id: string
  isLoading: boolean
  label: string
  onSubmit: (form: FormData) => unknown
}

function FileForm({ accept = '.csv,text/csv', id, isLoading, label, onSubmit }: FileFormProps) {
  const { t } = useTranslation()
  const [file, setFile] = useState<File>()

  const submit = (event: FormEvent) => {
    event.preventDefault()
    if (file) {
      const form = new FormData()
      form.append('file', file)
      onSubmit(form)
    }
  }

  return (
    <Form as="form" onSubmit={submit}>
      <label htmlFor={id}>{label}</label>
      <input accept={accept} id={id} onChange={event => setFile(event.target.files?.[0])} type="file" />
      <SecondaryButton disabled={!file || isLoading} type="submit">
        {isLoading ? t.admin.importing : t.admin.import}
      </SecondaryButton>
    </Form>
  )
}

function Errors({ messages }: { messages: string[] }) {
  if (messages.length === 0) {
    return null
  }

  return (
    <ErrorList>
      {messages.map(message => (
        <li key={message}>{message}</li>
      ))}
    </ErrorList>
  )
}

const Section = styled.section`
  margin-top: 32px;
  display: flex;
  flex-direction: column;
  gap: 12px;
  max-width: 760px;
`

const Form = styled(Card)`
  padding: 16px;
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 12px;

  label {
    min-width: 120px;
    font-weight: 500;
  }

  input {
    flex: 1 1 240px;
    min-width: 0;
  }
`

const ErrorList = styled.ul`
  margin: 8px 0 0;
  padding-left: 18px;
  font-size: 13px;
  color: ${COLORS.reject};
`
